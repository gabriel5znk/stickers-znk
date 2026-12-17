package com.stickerforge.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import com.stickerforge.app.domain.AnimatedWebpEncoder
import com.stickerforge.app.domain.StickerProcessor
import com.stickerforge.app.model.CropParameters
import com.stickerforge.app.model.PackStickerItem
import com.stickerforge.app.model.VideoSpeedConfig
import com.stickerforge.app.ui.components.CropGuideGrid
import com.stickerforge.app.ui.components.StickerMetadataDialog
import com.stickerforge.app.ui.components.TransparencyGrid
import com.stickerforge.app.ui.components.VideoSpeedConfigDialog
import com.stickerforge.app.ui.components.formatSummary
import com.stickerforge.app.util.tr
import com.stickerforge.app.ui.theme.CardDark
import com.stickerforge.app.ui.theme.EmeraldLight
import com.stickerforge.app.ui.theme.EmeraldPrimary
import com.stickerforge.app.ui.theme.SurfaceDark
import com.stickerforge.app.ui.theme.TextPrimary
import com.stickerforge.app.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

enum class CropAutoFitMode {
    NONE,
    FIT_WIDTH,
    FIT_HEIGHT
}

private enum class DragEdge {
    NONE, LEFT, RIGHT, TOP, BOTTOM, MOVE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CropScreen(
    stickerItem: PackStickerItem,
    packMaxDurationMs: Long = VideoSpeedConfig.MAX_WHATSAPP_DURATION_MS,
    isProcessing: Boolean,
    onBack: () -> Unit,
    onSaveCrop: (CropParameters, VideoSpeedConfig) -> Unit,
    onRedownloadExtendedSource: (suspend () -> Uri?)? = null,
    onSaveMetadata: ((name: String, emojis: List<String>, accessibilityText: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    var scale by remember { mutableFloatStateOf(stickerItem.cropParams.scale) }
    var offsetX by remember { mutableFloatStateOf(stickerItem.cropParams.offsetX) }
    var offsetY by remember { mutableFloatStateOf(stickerItem.cropParams.offsetY) }
    var rotation by remember { mutableFloatStateOf(stickerItem.cropParams.rotationDegrees) }
    var measuredViewportPx by remember { mutableFloatStateOf(512f) }

    var cropLeft by remember { mutableFloatStateOf(stickerItem.cropParams.cropLeft) }
    var cropTop by remember { mutableFloatStateOf(stickerItem.cropParams.cropTop) }
    var cropRight by remember { mutableFloatStateOf(stickerItem.cropParams.cropRight) }
    var cropBottom by remember { mutableFloatStateOf(stickerItem.cropParams.cropBottom) }
    var isRectCropMode by remember { mutableStateOf(stickerItem.cropParams.hasManualRectCrop) }

    var removeBackground by remember { mutableStateOf(stickerItem.cropParams.removeBackground) }
    var bgTolerance by remember { mutableIntStateOf(stickerItem.cropParams.bgRemovalTolerance) }

    var speedConfig by remember { mutableStateOf(VideoSpeedConfig()) }
    var showMetadataDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var hasLoadedExtendedFrames by remember(stickerItem.id) { mutableStateOf(false) }
    var isLoadingExtendedSource by remember(stickerItem.id) { mutableStateOf(false) }
    var activeSourceUri by remember(stickerItem.id) { mutableStateOf(stickerItem.sourceUri) }

    var autoFitMode by remember { mutableStateOf(CropAutoFitMode.NONE) }
    var detectedBounds by remember { mutableStateOf<Rect?>(null) }
    var sourceDimensions by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    var previewSourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var processedPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var animatedPreviewFrames by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var animatedBaseFrameDurationMs by remember { mutableIntStateOf(66) }
    var animatedPreviewFramePos by remember { mutableIntStateOf(0) }

    val animatedPlaybackPlan = remember(animatedPreviewFrames, animatedBaseFrameDurationMs, speedConfig, packMaxDurationMs) {
        AnimatedWebpEncoder.computePlaybackPlan(
            totalFrames = animatedPreviewFrames.size,
            baseFrameDurationMs = animatedBaseFrameDurationMs,
            speedConfig = speedConfig,
            packMaxDurationMs = packMaxDurationMs
        )
    }

    LaunchedEffect(animatedPlaybackPlan, animatedPreviewFrames) {
        animatedPreviewFramePos = 0
        if (animatedPreviewFrames.isNotEmpty() && animatedPlaybackPlan.frameIndices.size > 1) {
            while (true) {
                delay(animatedPlaybackPlan.frameDurationMs.toLong())
                animatedPreviewFramePos = (animatedPreviewFramePos + 1) % animatedPlaybackPlan.frameIndices.size
            }
        }
    }

    DisposableEffect(stickerItem.id) {
        onDispose {
            previewSourceBitmap?.let { if (!it.isRecycled) it.recycle() }
            processedPreviewBitmap?.let { if (!it.isRecycled) it.recycle() }
            animatedPreviewFrames.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    LaunchedEffect(stickerItem.id) {
        withContext(Dispatchers.IO) {
            try {
                if (stickerItem.isAnimated) {
                    val sourceFile = try {
                        if (stickerItem.sourceUri.scheme == "file" && stickerItem.sourceUri.path != null) {
                            File(stickerItem.sourceUri.path!!)
                        } else null
                    } catch (e: Exception) { null }

                    val targetFile = if (sourceFile != null && sourceFile.exists()) {
                        sourceFile
                    } else {
                        stickerItem.processedSticker.file
                    }

                    val fastProcessedFile = stickerItem.processedSticker.file
                    val useFastProcessedWebp = !stickerItem.cropParams.hasAnyTransformOrCrop && fastProcessedFile.exists()

                    val webpFileToRead = if (useFastProcessedWebp) fastProcessedFile else targetFile
                    val webpBytes = try {
                        if (webpFileToRead.exists()) webpFileToRead.readBytes() else null
                    } catch (e: Exception) { null }

                    val webpFrames = if (webpBytes != null && webpBytes.size >= 12) {
                        AnimatedWebpEncoder.extractFramesFromAnimatedWebp(webpBytes)
                    } else null

                    val (animFrames, baseFrameDurMs) = if (webpFrames != null && webpFrames.frames.isNotEmpty()) {
                        webpFrames to webpFrames.frameDurationMs
                    } else {
                        val uriToDecode = if (targetFile.exists()) Uri.fromFile(targetFile) else activeSourceUri
                        val videoSeq = AnimatedWebpEncoder.extractFramesWithTiming(
                            context = context,
                            uri = uriToDecode,
                            speedConfig = speedConfig,
                            packMaxDurationMs = com.stickerforge.app.model.VideoSpeedConfig.MAX_WHATSAPP_DURATION_MS
                        )
                        videoSeq to videoSeq.frameDurationMs
                    }

                    if (animFrames.frames.isNotEmpty()) {
                        sourceDimensions = Pair(animFrames.frames.first().width, animFrames.frames.first().height)
                        val scaledPreviews = animFrames.frames.map { frame ->
                            val previewSize = 512
                            if (frame.width > previewSize || frame.height > previewSize) {
                                val ratio = minOf(previewSize.toFloat() / frame.width, previewSize.toFloat() / frame.height)
                                val w = (frame.width * ratio).toInt().coerceAtLeast(1)
                                val h = (frame.height * ratio).toInt().coerceAtLeast(1)
                                val scaled = Bitmap.createScaledBitmap(frame, w, h, true)
                                frame.recycle()
                                scaled
                            } else {
                                frame
                            }
                        }
                        animatedBaseFrameDurationMs = baseFrameDurMs
                        animatedPreviewFrames = scaledPreviews
                        val sampleStep = (scaledPreviews.size / 12).coerceAtLeast(1)
                        val sampledForBounds = scaledPreviews.filterIndexed { idx, _ -> idx % sampleStep == 0 }
                        detectedBounds = StickerProcessor.findUnionContentBounds(sampledForBounds)
                    } else {
                        val bmp = StickerProcessor.loadSampledBitmap(context, Uri.fromFile(targetFile), 512)
                        if (bmp != null) {
                            sourceDimensions = Pair(bmp.width, bmp.height)
                            detectedBounds = StickerProcessor.findContentBounds(bmp)
                            bmp.recycle()
                        }
                    }
                } else {
                    val bmp = StickerProcessor.loadSampledBitmap(context, stickerItem.sourceUri, 1024)
                        ?: StickerProcessor.loadSampledBitmap(context, Uri.fromFile(stickerItem.processedSticker.file), 512)
                    if (bmp != null) {
                        previewSourceBitmap = bmp
                        sourceDimensions = Pair(bmp.width, bmp.height)
                        detectedBounds = StickerProcessor.findContentBounds(bmp)
                    }
                }
            } catch (ignored: Exception) {}
        }
    }

    // Genera vista previa en tiempo real cuando el usuario activa quitar fondo o recorte exacto X/Y en estaticos
    LaunchedEffect(previewSourceBitmap, removeBackground, bgTolerance, cropLeft, cropTop, cropRight, cropBottom, isRectCropMode) {
        val src = previewSourceBitmap ?: return@LaunchedEffect
        val hasRectCrop = cropLeft > 0.005f || cropTop > 0.005f || cropRight < 0.995f || cropBottom < 0.995f
        if (!removeBackground && (!hasRectCrop || isRectCropMode)) {
            processedPreviewBitmap = null
            return@LaunchedEffect
        }
        val rendered = withContext(Dispatchers.IO) {
            try {
                var working = src
                var bgTemp: Bitmap? = null
                if (removeBackground) {
                    bgTemp = StickerProcessor.removeBackgroundFloodFill(src, bgTolerance)
                    working = bgTemp
                }
                if (hasRectCrop && !isRectCropMode) {
                    val l = (cropLeft.coerceIn(0f, 0.95f) * working.width).toInt()
                    val t = (cropTop.coerceIn(0f, 0.95f) * working.height).toInt()
                    val r = (cropRight.coerceIn(0.05f, 1f) * working.width).toInt()
                    val b = (cropBottom.coerceIn(0.05f, 1f) * working.height).toInt()
                    val w = (r - l).coerceAtLeast(1)
                    val h = (b - t).coerceAtLeast(1)
                    val cropped = Bitmap.createBitmap(working, l, t, w, h)
                    bgTemp?.recycle()
                    cropped
                } else {
                    bgTemp ?: working.copy(Bitmap.Config.ARGB_8888, false)
                }
            } catch (e: Exception) {
                null
            }
        }
        val old = processedPreviewBitmap
        processedPreviewBitmap = rendered
        if (old != null && old != rendered && !old.isRecycled) {
            old.recycle()
        }
    }

    LaunchedEffect(showSpeedDialog) {
        if (showSpeedDialog && stickerItem.isAnimated && !hasLoadedExtendedFrames) {
            isLoadingExtendedSource = true
            try {
                val currentSourceDurationMs = animatedPreviewFrames.size * animatedBaseFrameDurationMs.toLong()
                if (stickerItem.extractSourceUrl() != null && currentSourceDurationMs <= 10_500L && onRedownloadExtendedSource != null) {
                    val refreshedUri = onRedownloadExtendedSource.invoke()
                    if (refreshedUri != null) {
                        activeSourceUri = refreshedUri
                    }
                }
                withContext(Dispatchers.IO) {
                    val sourceFile = try {
                        if (activeSourceUri.scheme == "file" && activeSourceUri.path != null) File(activeSourceUri.path!!) else null
                    } catch (e: Exception) { null }
                    val targetFile = if (sourceFile != null && sourceFile.exists()) sourceFile else stickerItem.processedSticker.file
                    val webpBytes = try { if (targetFile.exists()) targetFile.readBytes() else null } catch (e: Exception) { null }
                    val webpFrames = if (webpBytes != null && webpBytes.size >= 12) {
                        AnimatedWebpEncoder.extractFramesFromAnimatedWebp(webpBytes)
                    } else null
                    if (webpFrames == null || webpFrames.frames.isEmpty()) {
                        val uriToDecode = if (targetFile.exists()) Uri.fromFile(targetFile) else activeSourceUri
                        val extSeq = AnimatedWebpEncoder.extractFramesWithTiming(
                            context = context,
                            uri = uriToDecode,
                            speedConfig = VideoSpeedConfig(
                                mode = com.stickerforge.app.model.VideoDurationMode.CUSTOM_SPEED,
                                speedMultiplier = 3.0f
                            ),
                            packMaxDurationMs = VideoSpeedConfig.MAX_WHATSAPP_DURATION_MS
                        )
                        if (extSeq.frames.isNotEmpty()) {
                            val scaledExt = extSeq.frames.map { frame ->
                                val previewSize = 512
                                if (frame.width > previewSize || frame.height > previewSize) {
                                    val ratio = minOf(previewSize.toFloat() / frame.width, previewSize.toFloat() / frame.height)
                                    val w = (frame.width * ratio).toInt().coerceAtLeast(1)
                                    val h = (frame.height * ratio).toInt().coerceAtLeast(1)
                                    val scaled = Bitmap.createScaledBitmap(frame, w, h, true)
                                    frame.recycle()
                                    scaled
                                } else frame
                            }
                            animatedBaseFrameDurationMs = (extSeq.frameDurationMs * 3).coerceIn(30, 500)
                            animatedPreviewFrames = scaledExt
                        }
                    }
                }
                hasLoadedExtendedFrames = true
            } finally {
                isLoadingExtendedSource = false
            }
        }
    }

    if (showSpeedDialog) {
        VideoSpeedConfigDialog(
            packName = stickerItem.displayNameWithoutUrl().ifBlank { tr("Sticker animado", "Animated sticker") },
            packMaxDurationMs = packMaxDurationMs,
            initialConfig = speedConfig,
            previewFrames = animatedPreviewFrames,
            baseFrameDurationMs = animatedBaseFrameDurationMs,
            isLoadingExtendedSource = isLoadingExtendedSource,
            onDismiss = { showSpeedDialog = false },
            onConfirm = { updated ->
                speedConfig = updated
                showSpeedDialog = false
            }
        )
    }

    if (showMetadataDialog && onSaveMetadata != null) {
        StickerMetadataDialog(
            stickerItem = stickerItem,
            onDismiss = { showMetadataDialog = false },
            onSave = { name, emojis, accessibilityText ->
                onSaveMetadata(name, emojis, accessibilityText)
                showMetadataDialog = false
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = tr("Ajustar Sticker (512x512)", "Adjust Sticker (512x512)"),
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                },
                navigationIcon = {
                    IconButton(
                        enabled = !isProcessing,
                        onClick = onBack
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = tr("Volver", "Back"),
                            tint = TextPrimary
                        )
                    }
                },
                actions = {
                    if (onSaveMetadata != null) {
                        IconButton(
                            enabled = !isProcessing,
                            onClick = { showMetadataDialog = true }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Label,
                                contentDescription = tr("Editar emojis y palabras clave", "Edit emojis & keywords"),
                                tint = EmeraldLight
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceDark)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (isRectCropMode) {
                    tr("Arrastra los bordes del recuadro para recortar exactamente en X e Y. Se centrara proporcionalmente.", "Drag the box edges to crop precisely on X and Y. It will center proportionally.")
                } else {
                    tr("Puedes desplazar, hacer zoom o rotar. Los bordes transparentes se mantendran en el sticker final.", "You can pan, zoom, or rotate. Transparent edges stay in the final sticker.")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center,
                fontSize = 13.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Conmutador entre Mover/Zoom y Recorte exacto X/Y
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                FilterChip(
                    selected = !isRectCropMode,
                    onClick = { isRectCropMode = false },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.OpenWith,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(tr("Mover / Zoom", "Pan / Zoom"), fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = EmeraldPrimary.copy(alpha = 0.2f),
                        selectedLabelColor = EmeraldPrimary
                    )
                )
                FilterChip(
                    selected = isRectCropMode,
                    onClick = { isRectCropMode = true },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Crop,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(tr("Recorte exacto X / Y", "Exact X / Y Crop"), fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = EmeraldPrimary.copy(alpha = 0.2f),
                        selectedLabelColor = EmeraldPrimary
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Lienzo interactivo 1:1
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceDark)
                    .border(2.dp, EmeraldPrimary, RoundedCornerShape(12.dp))
                    .clipToBounds(),
                contentAlignment = Alignment.Center
            ) {
                val boxWidthPx = with(density) { maxWidth.toPx() }
                measuredViewportPx = boxWidthPx

                TransparencyGrid()

                val dims = sourceDimensions
                val activePreviewBmp = processedPreviewBitmap

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (isRectCropMode) {
                                Modifier
                            } else {
                                Modifier.pointerInput(Unit) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        scale = (scale * zoom).coerceIn(0.4f, 5.0f)
                                        offsetX += pan.x
                                        offsetY += pan.y
                                        autoFitMode = CropAutoFitMode.NONE
                                    }
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val transformModifier = if (isRectCropMode) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offsetX
                                translationY = offsetY
                                rotationZ = rotation
                            }
                    }

                    val staticPreviewBmp = activePreviewBmp ?: previewSourceBitmap
                    if (!stickerItem.isAnimated && staticPreviewBmp != null && !staticPreviewBmp.isRecycled) {
                        Image(
                            bitmap = staticPreviewBmp.asImageBitmap(),
                            contentDescription = tr("Recorte de sticker", "Sticker crop"),
                            contentScale = ContentScale.Fit,
                            modifier = transformModifier
                        )
                    } else if (stickerItem.isAnimated && animatedPreviewFrames.isNotEmpty() && animatedPlaybackPlan.frameIndices.isNotEmpty()) {
                        val frameIdx = animatedPlaybackPlan.frameIndices[
                            animatedPreviewFramePos.coerceIn(0, animatedPlaybackPlan.frameIndices.size - 1)
                        ]
                        val frameBmp = animatedPreviewFrames.getOrNull(frameIdx)
                        if (frameBmp != null && !frameBmp.isRecycled) {
                            Image(
                                bitmap = frameBmp.asImageBitmap(),
                                contentDescription = tr("Vista previa animada en tiempo real", "Real-time animated preview"),
                                contentScale = ContentScale.Fit,
                                modifier = transformModifier
                            )
                        }
                    } else {
                        val modelData = if (stickerItem.isAnimated) {
                            stickerItem.processedSticker.file
                        } else if (stickerItem.sourceUri.scheme == "file" &&
                            stickerItem.sourceUri.path?.let { File(it).exists() } == true
                        ) {
                            stickerItem.sourceUri
                        } else {
                            stickerItem.processedSticker.file
                        }

                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(modelData)
                                .decoderFactory(
                                    if (Build.VERSION.SDK_INT >= 28) {
                                        ImageDecoderDecoder.Factory()
                                    } else {
                                        GifDecoder.Factory()
                                    }
                                )
                                .crossfade(true)
                                .build(),
                            contentDescription = tr("Recorte de sticker", "Sticker crop"),
                            contentScale = ContentScale.Fit,
                            modifier = transformModifier
                        )
                    }
                }

                if (isRectCropMode) {
                    val imgW = if (dims != null && dims.first > 0 && dims.second > 0) {
                        val fit = minOf(boxWidthPx / dims.first.toFloat(), boxWidthPx / dims.second.toFloat())
                        dims.first.toFloat() * fit
                    } else boxWidthPx
                    val imgH = if (dims != null && dims.first > 0 && dims.second > 0) {
                        val fit = minOf(boxWidthPx / dims.first.toFloat(), boxWidthPx / dims.second.toFloat())
                        dims.second.toFloat() * fit
                    } else boxWidthPx
                    val imgLeft = (boxWidthPx - imgW) / 2f
                    val imgTop = (boxWidthPx - imgH) / 2f

                    var activeEdge by remember { mutableStateOf(DragEdge.NONE) }

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(imgW, imgH, imgLeft, imgTop) {
                                val touchSlopPx = 38f
                                detectDragGestures(
                                    onDragStart = { start ->
                                        val rectL = imgLeft + cropLeft * imgW
                                        val rectR = imgLeft + cropRight * imgW
                                        val rectT = imgTop + cropTop * imgH
                                        val rectB = imgTop + cropBottom * imgH

                                        val nearL = abs(start.x - rectL) <= touchSlopPx
                                        val nearR = abs(start.x - rectR) <= touchSlopPx
                                        val nearT = abs(start.y - rectT) <= touchSlopPx
                                        val nearB = abs(start.y - rectB) <= touchSlopPx

                                        activeEdge = when {
                                            nearL && !nearR -> DragEdge.LEFT
                                            nearR && !nearL -> DragEdge.RIGHT
                                            nearT && !nearB -> DragEdge.TOP
                                            nearB && !nearT -> DragEdge.BOTTOM
                                            start.x in rectL..rectR && start.y in rectT..rectB -> DragEdge.MOVE
                                            else -> DragEdge.NONE
                                        }
                                    },
                                    onDragEnd = { activeEdge = DragEdge.NONE },
                                    onDragCancel = { activeEdge = DragEdge.NONE }
                                ) { change, dragAmount ->
                                    change.consume()
                                    val dx = dragAmount.x / imgW.coerceAtLeast(1f)
                                    val dy = dragAmount.y / imgH.coerceAtLeast(1f)
                                    val minSpan = 0.12f
                                    when (activeEdge) {
                                        DragEdge.LEFT -> {
                                            cropLeft = (cropLeft + dx).coerceIn(0f, cropRight - minSpan)
                                        }
                                        DragEdge.RIGHT -> {
                                            cropRight = (cropRight + dx).coerceIn(cropLeft + minSpan, 1f)
                                        }
                                        DragEdge.TOP -> {
                                            cropTop = (cropTop + dy).coerceIn(0f, cropBottom - minSpan)
                                        }
                                        DragEdge.BOTTOM -> {
                                            cropBottom = (cropBottom + dy).coerceIn(cropTop + minSpan, 1f)
                                        }
                                        DragEdge.MOVE -> {
                                            val w = cropRight - cropLeft
                                            val h = cropBottom - cropTop
                                            val nextL = (cropLeft + dx).coerceIn(0f, 1f - w)
                                            val nextT = (cropTop + dy).coerceIn(0f, 1f - h)
                                            cropLeft = nextL
                                            cropRight = nextL + w
                                            cropTop = nextT
                                            cropBottom = nextT + h
                                        }
                                        DragEdge.NONE -> {}
                                    }
                                }
                            }
                    ) {
                        val rectL = imgLeft + cropLeft * imgW
                        val rectR = imgLeft + cropRight * imgW
                        val rectT = imgTop + cropTop * imgH
                        val rectB = imgTop + cropBottom * imgH
                        val rectW = (rectR - rectL).coerceAtLeast(1f)
                        val rectH = (rectB - rectT).coerceAtLeast(1f)

                        val maskColor = Color.Black.copy(alpha = 0.58f)
                        drawRect(maskColor, Offset.Zero, Size(size.width, rectT))
                        drawRect(maskColor, Offset(0f, rectB), Size(size.width, size.height - rectB))
                        drawRect(maskColor, Offset(0f, rectT), Size(rectL, rectH))
                        drawRect(maskColor, Offset(rectR, rectT), Size(size.width - rectR, rectH))

                        drawRect(
                            color = EmeraldPrimary,
                            topLeft = Offset(rectL, rectT),
                            size = Size(rectW, rectH),
                            style = Stroke(width = 3.dp.toPx())
                        )

                        val handleLen = 18.dp.toPx()
                        val handleThick = 4.dp.toPx()
                        // Marcadores en los 4 lados (ejes X e Y)
                        drawLine(
                            EmeraldLight,
                            Offset((rectL + rectR) / 2f - handleLen / 2f, rectT),
                            Offset((rectL + rectR) / 2f + handleLen / 2f, rectT),
                            strokeWidth = handleThick
                        )
                        drawLine(
                            EmeraldLight,
                            Offset((rectL + rectR) / 2f - handleLen / 2f, rectB),
                            Offset((rectL + rectR) / 2f + handleLen / 2f, rectB),
                            strokeWidth = handleThick
                        )
                        drawLine(
                            EmeraldLight,
                            Offset(rectL, (rectT + rectB) / 2f - handleLen / 2f),
                            Offset(rectL, (rectT + rectB) / 2f + handleLen / 2f),
                            strokeWidth = handleThick
                        )
                        drawLine(
                            EmeraldLight,
                            Offset(rectR, (rectT + rectB) / 2f - handleLen / 2f),
                            Offset(rectR, (rectT + rectB) / 2f + handleLen / 2f),
                            strokeWidth = handleThick
                        )
                    }
                } else {
                    CropGuideGrid()
                }
            }

            if (isRectCropMode) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardDark,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = tr("Recorte fino por eje (X: ${((cropRight - cropLeft) * 100).toInt()}% • Y: ${((cropBottom - cropTop) * 100).toInt()}%)", "Fine axis crop (X: ${((cropRight - cropLeft) * 100).toInt()}% • Y: ${((cropBottom - cropTop) * 100).toInt()}%)"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tr("Izquierda (X)", "Left (X)"), fontSize = 10.sp, color = TextSecondary)
                                Slider(
                                    value = cropLeft,
                                    onValueChange = { cropLeft = it.coerceIn(0f, cropRight - 0.12f) },
                                    valueRange = 0f..0.88f,
                                    colors = SliderDefaults.colors(thumbColor = EmeraldPrimary, activeTrackColor = EmeraldPrimary)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tr("Derecha (X)", "Right (X)"), fontSize = 10.sp, color = TextSecondary)
                                Slider(
                                    value = cropRight,
                                    onValueChange = { cropRight = it.coerceIn(cropLeft + 0.12f, 1f) },
                                    valueRange = 0.12f..1f,
                                    colors = SliderDefaults.colors(thumbColor = EmeraldPrimary, activeTrackColor = EmeraldPrimary)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tr("Arriba (Y)", "Top (Y)"), fontSize = 10.sp, color = TextSecondary)
                                Slider(
                                    value = cropTop,
                                    onValueChange = { cropTop = it.coerceIn(0f, cropBottom - 0.12f) },
                                    valueRange = 0f..0.88f,
                                    colors = SliderDefaults.colors(thumbColor = EmeraldLight, activeTrackColor = EmeraldLight)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tr("Abajo (Y)", "Bottom (Y)"), fontSize = 10.sp, color = TextSecondary)
                                Slider(
                                    value = cropBottom,
                                    onValueChange = { cropBottom = it.coerceIn(cropTop + 0.12f, 1f) },
                                    valueRange = 0.12f..1f,
                                    colors = SliderDefaults.colors(thumbColor = EmeraldLight, activeTrackColor = EmeraldLight)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Boton ciclico de ajuste inteligente de pixeles transparentes
            FilledTonalButton(
                onClick = {
                    isRectCropMode = false
                    val nextMode = when (autoFitMode) {
                        CropAutoFitMode.NONE -> CropAutoFitMode.FIT_WIDTH
                        CropAutoFitMode.FIT_WIDTH -> CropAutoFitMode.FIT_HEIGHT
                        CropAutoFitMode.FIT_HEIGHT -> CropAutoFitMode.NONE
                    }
                    autoFitMode = nextMode

                    when (nextMode) {
                        CropAutoFitMode.NONE -> {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                            rotation = 0f
                        }
                        CropAutoFitMode.FIT_WIDTH -> {
                            val bounds = detectedBounds
                            val dimsNow = sourceDimensions
                            if (bounds != null && dimsNow != null && bounds.width() > 0 && dimsNow.first > 0 && dimsNow.second > 0) {
                                val srcW = dimsNow.first.toFloat()
                                val srcH = dimsNow.second.toFloat()
                                val baseScale = minOf(512f / srcW, 512f / srcH)
                                val newScale = (512f / (bounds.width().toFloat() * baseScale)).coerceIn(0.4f, 5.0f)
                                val effectiveScale = baseScale * newScale
                                val scaleRatio = if (measuredViewportPx > 0f) 512f / measuredViewportPx else 1f
                                val targetTx = -(bounds.exactCenterX() - srcW / 2f) * effectiveScale
                                val targetTy = -(bounds.exactCenterY() - srcH / 2f) * effectiveScale
                                scale = newScale
                                offsetX = targetTx / scaleRatio
                                offsetY = targetTy / scaleRatio
                                rotation = 0f
                            }
                        }
                        CropAutoFitMode.FIT_HEIGHT -> {
                            val bounds = detectedBounds
                            val dimsNow = sourceDimensions
                            if (bounds != null && dimsNow != null && bounds.height() > 0 && dimsNow.first > 0 && dimsNow.second > 0) {
                                val srcW = dimsNow.first.toFloat()
                                val srcH = dimsNow.second.toFloat()
                                val baseScale = minOf(512f / srcW, 512f / srcH)
                                val newScale = (512f / (bounds.height().toFloat() * baseScale)).coerceIn(0.4f, 5.0f)
                                val effectiveScale = baseScale * newScale
                                val scaleRatio = if (measuredViewportPx > 0f) 512f / measuredViewportPx else 1f
                                val targetTx = -(bounds.exactCenterX() - srcW / 2f) * effectiveScale
                                val targetTy = -(bounds.exactCenterY() - srcH / 2f) * effectiveScale
                                scale = newScale
                                offsetX = targetTx / scaleRatio
                                offsetY = targetTy / scaleRatio
                                rotation = 0f
                            }
                        }
                    }
                },
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (autoFitMode != CropAutoFitMode.NONE) EmeraldPrimary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                val (icon, buttonText) = when (autoFitMode) {
                    CropAutoFitMode.NONE -> Pair(Icons.Default.AspectRatio, tr("Ajustar Completo (Bordes Transparentes)", "Fit Inside (Transparent Borders)"))
                    CropAutoFitMode.FIT_WIDTH -> Pair(Icons.Default.SwapHoriz, tr("Ajustar a lo Ancho (Sin margenes laterales)", "Fit Width (No side margins)"))
                    CropAutoFitMode.FIT_HEIGHT -> Pair(Icons.Default.SwapVert, tr("Ajustar a lo Alto (Sin margenes verticales)", "Fit Height (No top/bottom margins)"))
                }
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (autoFitMode != CropAutoFitMode.NONE) EmeraldPrimary else TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = buttonText,
                    color = if (autoFitMode != CropAutoFitMode.NONE) EmeraldPrimary else TextPrimary,
                    fontWeight = if (autoFitMode != CropAutoFitMode.NONE) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Controles de ajuste (Zoom, Rotacion, Reset)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = {
                        isRectCropMode = false
                        rotation = (rotation + 90f) % 360f
                    }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.RotateRight,
                        contentDescription = tr("Rotar 90 grados", "Rotate 90 degrees"),
                        tint = TextPrimary
                    )
                }

                FilledTonalIconButton(
                    onClick = {
                        isRectCropMode = false
                        scale = (scale + 0.2f).coerceAtMost(5f)
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.ZoomIn,
                        contentDescription = tr("Aumentar zoom", "Zoom in"),
                        tint = TextPrimary
                    )
                }

                FilledTonalIconButton(
                    onClick = {
                        scale = 1f
                        offsetX = 0f
                        offsetY = 0f
                        rotation = 0f
                        cropLeft = 0f
                        cropTop = 0f
                        cropRight = 1f
                        cropBottom = 1f
                        removeBackground = false
                        bgTolerance = 32
                        autoFitMode = CropAutoFitMode.NONE
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = tr("Restablecer posicion", "Reset position"),
                        tint = TextPrimary
                    )
                }
            }

            // Opcion de velocidad en stickers animados
            if (stickerItem.isAnimated) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { showSpeedDialog = true },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = null,
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Ajustes de velocidad", "Speed settings"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Text(
                            text = speedConfig.formatSummary(packMaxDurationMs),
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                // Eliminacion rapida opcional de fondo (desactivada por defecto)
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardDark,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoFixHigh,
                                    contentDescription = null,
                                    tint = if (removeBackground) EmeraldPrimary else TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = tr("Quitar fondo (rapido)", "Remove background (fast)"),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = tr("Elimina el color del borde exterior", "Removes the outer border color"),
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                            Switch(
                                checked = removeBackground,
                                onCheckedChange = { removeBackground = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = SurfaceDark,
                                    checkedTrackColor = EmeraldPrimary
                                )
                            )
                        }

                        if (removeBackground) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = tr("Tolerancia de color: $bgTolerance", "Color tolerance: $bgTolerance"),
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                            Slider(
                                value = bgTolerance.toFloat(),
                                onValueChange = { bgTolerance = it.toInt().coerceIn(8, 85) },
                                valueRange = 8f..85f,
                                colors = SliderDefaults.colors(
                                    thumbColor = EmeraldPrimary,
                                    activeTrackColor = EmeraldPrimary
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Boton de accion para guardar el ajuste del sticker
            Button(
                onClick = {
                    onSaveCrop(
                        CropParameters(
                            scale = scale,
                            offsetX = offsetX,
                            offsetY = offsetY,
                            rotationDegrees = rotation,
                            viewportSizePx = measuredViewportPx,
                            cropLeft = cropLeft,
                            cropTop = cropTop,
                            cropRight = cropRight,
                            cropBottom = cropBottom,
                            removeBackground = if (stickerItem.isAnimated) false else removeBackground,
                            bgRemovalTolerance = bgTolerance
                        ),
                        speedConfig
                    )
                },
                enabled = !isProcessing,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(
                        color = SurfaceDark,
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("Guardando cambios...", "Saving changes..."),
                        fontWeight = FontWeight.Bold,
                        color = SurfaceDark
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = SurfaceDark
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("Guardar Sticker (512x512 WebP)", "Save Sticker (512x512 WebP)"),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = SurfaceDark
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onBack,
                enabled = !isProcessing,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(text = tr("Cancelar", "Cancel"), color = TextPrimary)
            }
        }
    }
}
