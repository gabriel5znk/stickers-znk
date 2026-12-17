package com.stickerforge.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import com.stickerforge.app.ui.components.VideoSpeedConfigDialog
import com.stickerforge.app.ui.components.formatSummary
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.platform.LocalClipboardManager
import com.stickerforge.app.ui.components.StickerAudioDialog
import com.stickerforge.app.ui.components.StickerMetadataDialog
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.mutableFloatStateOf
import com.stickerforge.app.model.PackSortOption
import com.stickerforge.app.model.VideoDurationMode
import com.stickerforge.app.model.VideoSpeedConfig
import com.stickerforge.app.model.sortedByOption
import com.stickerforge.app.ui.components.PackSearchAndSortBar
import com.stickerforge.app.util.tr
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import android.os.Build
import com.stickerforge.app.R
import com.stickerforge.app.domain.SocialPlatform
import com.stickerforge.app.domain.UniversalMediaResolver
import com.stickerforge.app.model.PackStickerItem
import com.stickerforge.app.model.StickerPack
import com.stickerforge.app.ui.components.TransparencyGrid
import com.stickerforge.app.ui.theme.AccentTeal
import com.stickerforge.app.ui.theme.AnimatedPurple
import com.stickerforge.app.ui.theme.CardDark
import com.stickerforge.app.ui.theme.EmeraldLight
import com.stickerforge.app.ui.theme.EmeraldPrimary
import com.stickerforge.app.ui.theme.ErrorRed
import com.stickerforge.app.ui.theme.SurfaceDark
import com.stickerforge.app.ui.theme.TextPrimary
import com.stickerforge.app.ui.theme.TextSecondary
import com.stickerforge.app.ui.theme.WarningAmber
import com.stickerforge.app.ui.viewmodel.CurrentScreen
import com.stickerforge.app.ui.viewmodel.StickerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PackDetailScreen(
    viewModel: StickerViewModel,
    onProceedToPhase3: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val activePack = uiState.activePack

    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var stickerIdToDelete by remember { mutableStateOf<String?>(null) }
    var showUrlImportDialog by remember { mutableStateOf(false) }
    var showAddAnimatedOptionsDialog by remember { mutableStateOf(false) }
    var showAddStaticOptionsDialog by remember { mutableStateOf(false) }
    var pendingSpeedConfig by remember { mutableStateOf(VideoSpeedConfig()) }
    var pendingKeepAudio by remember { mutableStateOf(false) }
    var stickerIdForAudio by remember { mutableStateOf<String?>(null) }

    // Multi-image photo picker (permite seleccionar hasta 30 de una sola vez)
    val multiImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 30)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addImagesToActivePack(
                context.contentResolver,
                context,
                uris,
                pendingSpeedConfig,
                keepAudio = pendingKeepAudio
            )
            pendingKeepAudio = false
        }
    }

    val onAddMediaClick = {
        if (!uiState.isProcessing) {
            if (activePack.isAnimated) {
                showAddAnimatedOptionsDialog = true
            } else {
                showAddStaticOptionsDialog = true
            }
        }
    }

    LaunchedEffect(activePack.id) {
        viewModel.ensurePlaceholdersBalancedForActivePack(context)
    }

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let { error ->
            snackbarHostState.showSnackbar(error)
            viewModel.dismissError()
        }
    }

    LaunchedEffect(uiState.warningMessage) {
        uiState.warningMessage?.let { warning ->
            snackbarHostState.showSnackbar(warning)
            viewModel.dismissWarning()
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        uiState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissStatusMessage()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            var showOverflowMenu by remember { mutableStateOf(false) }
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { viewModel.navigateBackToPacksList() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back),
                            tint = TextPrimary
                        )
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = if (activePack.isAnimated) AnimatedPurple else AccentTeal,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (activePack.isAnimated) Icons.Default.Animation else Icons.Default.Image,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = activePack.name,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (activePack.isAnimated) tr("Animado", "Animated") else tr("Estatico", "Static"),
                                    fontSize = 11.sp,
                                    color = if (activePack.isAnimated) AnimatedPurple else AccentTeal,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = tr(" • ${activePack.publisher}", " • ${activePack.publisher}"),
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Text(
                                    text = " • ${activePack.count}/30",
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.navigateTo(CurrentScreen.PREVIEW) }) {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = tr("Vista Previa de WhatsApp", "WhatsApp Preview"),
                            tint = AccentTeal
                        )
                    }
                    IconButton(onClick = { showRenameDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = tr("Editar nombre y autor", "Edit name and author"),
                            tint = EmeraldLight
                        )
                    }
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = tr("Mas opciones", "More options"),
                                tint = TextSecondary
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                            modifier = Modifier.background(CardDark)
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        tr("Importar desde enlace (URL)", "Import from link (URL)"),
                                        color = TextPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Link, contentDescription = null, tint = AccentTeal)
                                },
                                enabled = !uiState.isProcessing,
                                onClick = {
                                    showOverflowMenu = false
                                    showUrlImportDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(tr("Eliminar pack", "Delete pack"), color = ErrorRed)
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Delete, contentDescription = null, tint = ErrorRed)
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    showDeleteConfirm = true
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceDark)
            )
        },
        floatingActionButton = {
            if (!activePack.isFull) {
                FloatingActionButton(
                    onClick = onAddMediaClick,
                    containerColor = EmeraldPrimary,
                    contentColor = SurfaceDark
                ) {
                    Icon(
                        imageVector = Icons.Default.AddPhotoAlternate,
                        contentDescription = stringResource(R.string.add_more_images)
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.isProcessing) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            color = EmeraldPrimary,
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = uiState.processingProgress.ifBlank { tr("Procesando stickers a 512x512 WebP...", "Processing stickers to 512x512 WebP...") },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Grid de stickers o vista vacia
            if (activePack.stickers.isEmpty()) {
                EmptyPackView(
                    isAnimated = activePack.isAnimated,
                    onSelectImages = onAddMediaClick,
                    onImportUrl = { showUrlImportDialog = true },
                    onProceedToPhase3 = onProceedToPhase3
                )
            } else {
                PackStickersGrid(
                    pack = activePack,
                    onEditSticker = { sticker ->
                        viewModel.startEditingSticker(sticker)
                    },
                    onEditMetadata = { sticker ->
                        viewModel.startEditingMetadata(sticker)
                    },
                    onEditAudio = { sticker ->
                        stickerIdForAudio = sticker.id
                    },
                    onMoveSticker = { sticker ->
                        viewModel.startMovingSticker(sticker)
                    },
                    onDeleteSticker = { stickerId ->
                        if (uiState.skipDeleteStickerConfirm) {
                            viewModel.removeStickerFromActivePack(stickerId, context)
                        } else {
                            stickerIdToDelete = stickerId
                        }
                    },
                    onAddMore = onAddMediaClick,
                    onProceedToPhase3 = onProceedToPhase3
                )
            }
        }
    }

    // Dialogo de confirmacion al eliminar un sticker individual
    stickerIdToDelete?.let { pendingId ->
        var dontAskAgain by remember(pendingId) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { stickerIdToDelete = null },
            title = {
                Text(
                    text = tr("Eliminar sticker", "Delete sticker"),
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Column {
                    Text(
                        text = tr("¿Estas seguro de que deseas eliminar este sticker del paquete?", "Are you sure you want to delete this sticker from the pack?"),
                        color = TextSecondary,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { dontAskAgain = !dontAskAgain }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = dontAskAgain,
                            onCheckedChange = { dontAskAgain = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = EmeraldPrimary,
                                uncheckedColor = TextSecondary
                            )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tr("No volver a preguntar", "Don't ask again"),
                            color = TextPrimary,
                            fontSize = 13.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (dontAskAgain) {
                            viewModel.setSkipDeleteStickerConfirm(true)
                        }
                        viewModel.removeStickerFromActivePack(pendingId, context)
                        stickerIdToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                ) {
                    Text(tr("Eliminar", "Delete"), color = TextPrimary, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { stickerIdToDelete = null }) {
                    Text(tr("Cancelar", "Cancel"), color = TextSecondary)
                }
            },
            containerColor = SurfaceDark
        )
    }

    // Dialogo de gestion de audio del sticker
    stickerIdForAudio?.let { targetId ->
        val currentSticker = activePack.stickers.firstOrNull { it.id == targetId }
        if (currentSticker != null) {
            StickerAudioDialog(
                stickerItem = currentSticker,
                onDismiss = { stickerIdForAudio = null },
                onAttachAudio = { audioUri ->
                    viewModel.attachAudioToSticker(context, currentSticker.id, audioUri)
                },
                onRemoveAudio = {
                    viewModel.removeAudioFromSticker(currentSticker.id)
                },
                onDownloadOriginalAudio = {
                    viewModel.attachOriginalAudioFromSourceUrl(context, currentSticker.id)
                },
                onAttachAudioFromUrl = { audioUrl ->
                    viewModel.attachAudioFromUrl(context, currentSticker.id, audioUrl)
                }
            )
        } else {
            stickerIdForAudio = null
        }
    }

    // Dialogo de edicion de metadatos y emojis del sticker
    uiState.editingMetadataSticker?.let { sticker ->
        StickerMetadataDialog(
            stickerItem = sticker,
            onDismiss = { viewModel.dismissEditingMetadata() },
            onSave = { name, emojis, accessibilityText ->
                viewModel.updateStickerMetadata(sticker.id, name, emojis, accessibilityText)
            }
        )
    }

    // Dialogo de mover sticker a otro paquete
    uiState.movingSticker?.let { sticker ->
        MoveStickerDialog(
            sticker = sticker,
            sourcePack = activePack,
            availablePacks = uiState.packs,
            sortOption = uiState.packSortOption,
            onSelectSortOption = { viewModel.setPackSortOption(it) },
            onDismiss = { viewModel.dismissMovingSticker() },
            onSelectDestinationPack = { destinationPack ->
                viewModel.moveStickerToPack(
                    sticker = sticker,
                    fromPackId = activePack.id,
                    toPackId = destinationPack.id,
                    context = context,
                    onSuccess = { destName ->
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.msg_sticker_moved_success, destName)
                            )
                        }
                    },
                    onError = { errorMsg ->
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(errorMsg)
                        }
                    }
                )
            },
            onCreateNewPack = { name, isAnimated ->
                viewModel.createNewPack(name = name, isAnimated = isAnimated)
                // El nuevo paquete creado pasa a ser el activo, ahora movemos el sticker allí
                val newlyCreatedPack = viewModel.uiState.value.activePack
                viewModel.moveStickerToPack(
                    sticker = sticker,
                    fromPackId = activePack.id,
                    toPackId = newlyCreatedPack.id,
                    context = context,
                    onSuccess = { destName ->
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.msg_sticker_moved_success, destName)
                            )
                        }
                    }
                )
            }
        )
    }

    if (showRenameDialog) {
        EditPackDetailsDialog(
            currentName = activePack.name,
            currentPublisher = activePack.publisher,
            onDismiss = { showRenameDialog = false },
            onConfirm = { newName, newPublisher ->
                viewModel.updatePackDetails(activePack.id, newName, newPublisher)
                showRenameDialog = false
            }
        )
    }

    if (showDeleteConfirm) {
        DeletePackConfirmDialog(
            packName = activePack.name,
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                viewModel.deletePack(activePack.id)
                showDeleteConfirm = false
            }
        )
    }

    if (showUrlImportDialog) {
        UrlMediaImportDialog(
            packName = activePack.name,
            isAnimatedPack = activePack.isAnimated,
            packMaxDurationMs = activePack.effectiveMaxDurationMs,
            onDismiss = { showUrlImportDialog = false },
            onImport = { url, speedConfig, keepAudio ->
                showUrlImportDialog = false
                viewModel.addUrlMediaToActivePack(context, url, speedConfig, keepAudio = keepAudio)
            }
        )
    }

    if (showAddAnimatedOptionsDialog) {
        AddAnimatedMediaOptionsDialog(
            packName = activePack.name,
            packMaxDurationMs = activePack.effectiveMaxDurationMs,
            onDismiss = { showAddAnimatedOptionsDialog = false },
            onPickGallery = { config, keepAudio ->
                pendingSpeedConfig = config
                pendingKeepAudio = keepAudio
                multiImagePicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                )
            },
            onImportUrl = {
                showUrlImportDialog = true
            }
        )
    }

    if (showAddStaticOptionsDialog) {
        AddStaticMediaOptionsDialog(
            onDismiss = { showAddStaticOptionsDialog = false },
            onPickGallery = {
                multiImagePicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onImportUrl = {
                showUrlImportDialog = true
            }
        )
    }

    uiState.lastDiagnosticLog?.let { diagText ->
        val clipboardManager = LocalClipboardManager.current
        val coroutineScope = rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { viewModel.clearDiagnosticLog() },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("⚠️", fontSize = 20.sp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("Diagnóstico de Importación", "Import Diagnostics"),
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        fontSize = 17.sp
                    )
                }
            },
            text = {
                Column {
                    Text(
                        text = tr("Ocurrió un error al procesar el medio. Puedes copiar este diagnóstico para pegarlo y revisarlo en detalle:", "An error occurred while processing the media. You can copy these diagnostics to inspect them in detail:"),
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .background(Color(0xFF141A1F), shape = RoundedCornerShape(8.dp))
                            .border(1.dp, Color(0xFF2A3942), shape = RoundedCornerShape(8.dp))
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        SelectionContainer {
                            Text(
                                text = diagText,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = Color(0xFF81C784),
                                lineHeight = 15.sp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(diagText))
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(tr("Diagnóstico copiado al portapapeles", "Diagnostics copied to clipboard"))
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("Copiar Diagnóstico", "Copy Diagnostics"), color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.clearDiagnosticLog() }) {
                    Text(tr("Cerrar", "Close"), color = TextSecondary)
                }
            }
        )
    }
}

@Composable
fun PackStickersGrid(
    pack: StickerPack,
    onEditSticker: (PackStickerItem) -> Unit,
    onEditMetadata: (PackStickerItem) -> Unit,
    onEditAudio: (PackStickerItem) -> Unit,
    onMoveSticker: (PackStickerItem) -> Unit,
    onDeleteSticker: (String) -> Unit,
    onAddMore: () -> Unit,
    onProceedToPhase3: () -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Encabezado del paquete
        item(span = { GridItemSpan(3) }) {
            PackHeaderStatus(pack = pack, onProceedToPhase3 = onProceedToPhase3)
        }

        // Elementos de la cuadricula
        items(pack.stickers, key = { it.id }) { stickerItem ->
            if (stickerItem.isPlaceholder) {
                PlaceholderStickerCard(
                    onClick = onAddMore
                )
            } else {
                StickerGridCard(
                    stickerItem = stickerItem,
                    onEditCrop = { onEditSticker(stickerItem) },
                    onEditMetadata = { onEditMetadata(stickerItem) },
                    onEditAudio = { onEditAudio(stickerItem) },
                    onMove = { onMoveSticker(stickerItem) },
                    onDelete = { onDeleteSticker(stickerItem.id) }
                )
            }
        }

        // Boton agregar dentro de la cuadricula si aun no esta lleno
        if (!pack.isFull) {
            item {
                AddStickerSlotCard(onClick = onAddMore)
            }
        }
    }
}

@Composable
fun PackHeaderStatus(
    pack: StickerPack,
    onProceedToPhase3: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CardDark)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pack.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = tr("Autor: ${pack.publisher}", "Author: ${pack.publisher}") + " • " + if (pack.isAnimated) tr("Animado (WebP)", "Animated (WebP)") else tr("Estatico (WebP 512x512)", "Static (WebP 512x512)"),
                        fontSize = 11.sp,
                        color = if (pack.isAnimated) AnimatedPurple else AccentTeal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = if (pack.placeholderCount > 0) {
                        tr("${pack.realCount} (+${pack.placeholderCount} temporales) / 30", "${pack.realCount} (+${pack.placeholderCount} temporary) / 30")
                    } else {
                        stringResource(R.string.pack_count_format, pack.count)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (pack.canExport) EmeraldLight else WarningAmber,
                    maxLines = 1,
                    softWrap = false
                )
            }

            if (pack.placeholderCount > 0) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tr("Incluye ${pack.placeholderCount} sticker(s) de relleno transparente temporal para habilitar exportacion a WhatsApp.", "Includes ${pack.placeholderCount} temporary transparent filler sticker(s) to enable WhatsApp export."),
                    fontSize = 11.sp,
                    color = EmeraldLight.copy(alpha = 0.9f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (!pack.canExport) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = WarningAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.pack_min_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = WarningAmber
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onProceedToPhase3,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = EmeraldLight),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("Ver Metadatos y Tray Icon", "View Metadata & Tray Icon"),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = EmeraldLight,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.pack_valid_ready),
                        style = MaterialTheme.typography.bodySmall,
                        color = EmeraldLight
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = onProceedToPhase3,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        tint = SurfaceDark,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_next_phase),
                        fontWeight = FontWeight.Bold,
                        color = SurfaceDark
                    )
                }
            }
        }
    }
}

@Composable
fun PlaceholderStickerCard(
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = CardDark.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .border(
                    width = 1.dp,
                    color = Color(0x44FFFFFF),
                    shape = RoundedCornerShape(12.dp)
                )
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.AddPhotoAlternate,
                contentDescription = tr("Espacio disponible", "Available slot"),
                tint = EmeraldLight.copy(alpha = 0.8f),
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tr("Espacio disponible", "Available slot"),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = TextSecondary,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Text(
                text = tr("(Relleno temporal)", "(Temporary filler)"),
                fontSize = 8.sp,
                color = TextSecondary.copy(alpha = 0.7f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

@Composable
fun StickerGridCard(
    stickerItem: PackStickerItem,
    onEditCrop: () -> Unit,
    onEditMetadata: () -> Unit,
    onEditAudio: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = CardDark)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Lienzo con patron de transparencia (al pulsar abre la edicion de metadatos)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(SurfaceDark)
                    .clickable(onClick = onEditMetadata),
                contentAlignment = Alignment.Center
            ) {
                TransparencyGrid()

                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(stickerItem.processedSticker.file)
                        .decoderFactory(
                            if (Build.VERSION.SDK_INT >= 28) {
                                ImageDecoderDecoder.Factory()
                            } else {
                                GifDecoder.Factory()
                            }
                        )
                        .crossfade(true)
                        .build(),
                    contentDescription = "Sticker",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )

                // Etiqueta de peso en KB
                Surface(
                    color = SurfaceDark.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp)
                ) {
                    Text(
                        text = stickerItem.processedSticker.formattedSize,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }

                // Insignia discreta de audio si el sticker tiene sonido
                if (stickerItem.hasSound) {
                    Surface(
                        color = SurfaceDark.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = tr("Tiene audio", "Has audio"),
                            tint = EmeraldLight,
                            modifier = Modifier
                                .padding(3.dp)
                                .size(11.dp)
                        )
                    }
                }

                // Insignia de emojis asignados o aviso en esquina superior
                if (stickerItem.emojis.isNotEmpty()) {
                    Surface(
                        color = SurfaceDark.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(bottomStart = 8.dp),
                        modifier = Modifier.align(Alignment.TopEnd)
                    ) {
                        Text(
                            text = stickerItem.emojis.joinToString(" "),
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                } else {
                    Surface(
                        color = WarningAmber.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(bottomStart = 8.dp),
                        modifier = Modifier.align(Alignment.TopEnd)
                    ) {
                        Text(
                            text = tr("Sin emojis", "No emojis"),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = WarningAmber,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Barra de acciones: Recortar, Metadatos/Emojis, Mover y Eliminar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardDark)
                    .padding(horizontal = 1.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onEditCrop,
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Crop,
                        contentDescription = tr("Editar recorte", "Edit crop"),
                        tint = AccentTeal,
                        modifier = Modifier.size(14.dp)
                    )
                }

                IconButton(
                    onClick = onEditAudio,
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        imageVector = if (stickerItem.hasSound) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = tr("Gestionar audio", "Manage audio"),
                        tint = if (stickerItem.hasSound) EmeraldLight else TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }

                IconButton(
                    onClick = onMove,
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                        contentDescription = stringResource(R.string.action_move_sticker),
                        tint = Color(0xFF64B5F6),
                        modifier = Modifier.size(14.dp)
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = tr("Eliminar", "Delete"),
                        tint = Color(0xFFEA4335),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun AddStickerSlotCard(onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceDark)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.AddPhotoAlternate,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tr("Anadir", "Add"),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
fun EmptyPackView(
    isAnimated: Boolean,
    onSelectImages: () -> Unit,
    onImportUrl: (() -> Unit)? = null,
    onImportTwitter: (() -> Unit)? = null,
    onImportTikTok: (() -> Unit)? = null,
    onProceedToPhase3: () -> Unit
) {
    val handleImportUrl = onImportUrl ?: onImportTikTok ?: onImportTwitter

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            modifier = Modifier.size(90.dp),
            shape = CircleShape,
            color = SurfaceDark
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isAnimated) Icons.Default.Animation else Icons.Default.AddPhotoAlternate,
                    contentDescription = null,
                    tint = if (isAnimated) AnimatedPurple else EmeraldPrimary,
                    modifier = Modifier.size(48.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = if (isAnimated) tr("Paquete Animado Vacio", "Empty Animated Pack") else tr("Paquete Estatico Vacio", "Empty Static Pack"),
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = if (isAnimated) {
                tr("Selecciona entre 3 y 30 archivos animados o importa desde enlace (YouTube, Instagram, TikTok o X).", "Select 3 to 30 animated files or import from a link (YouTube, Instagram, TikTok, or X).")
            } else {
                stringResource(R.string.empty_pack_hint)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = onSelectImages,
            colors = ButtonDefaults.buttonColors(containerColor = if (isAnimated) AnimatedPurple else EmeraldPrimary),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Icon(
                imageVector = Icons.Default.AddPhotoAlternate,
                contentDescription = null,
                tint = Color.White
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.select_image_button),
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = Color.White
            )
        }

        if (handleImportUrl != null) {
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = handleImportUrl,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                border = BorderStroke(1.dp, Color(0x66FFFFFF)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Link,
                    contentDescription = null,
                    tint = AccentTeal,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = tr("Importar desde enlace (URL)", "Import from link (URL)"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color.White
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = onProceedToPhase3,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = EmeraldLight),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = tr("Ver Metadatos y Tray Icon", "View Metadata & Tray Icon"),
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun EditPackDetailsDialog(
    currentName: String,
    currentPublisher: String,
    onDismiss: () -> Unit,
    onConfirm: (newName: String, newPublisher: String) -> Unit
) {
    var name by remember { mutableStateOf(currentName) }
    var publisher by remember { mutableStateOf(currentPublisher) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.edit_pack_details_title),
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.pack_name_label)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedLabelColor = EmeraldLight,
                        unfocusedLabelColor = TextSecondary,
                        focusedBorderColor = EmeraldPrimary,
                        unfocusedBorderColor = Color(0x44FFFFFF)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = publisher,
                    onValueChange = { publisher = it },
                    label = { Text(stringResource(R.string.pack_publisher_label)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedLabelColor = EmeraldLight,
                        unfocusedLabelColor = TextSecondary,
                        focusedBorderColor = EmeraldPrimary,
                        unfocusedBorderColor = Color(0x44FFFFFF)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        name.ifBlank { currentName },
                        publisher.ifBlank { currentPublisher }
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
            ) {
                Text(
                    text = stringResource(R.string.btn_save),
                    color = SurfaceDark,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.btn_cancel),
                    color = TextSecondary
                )
            }
        },
        containerColor = SurfaceDark
    )
}

@Composable
fun UrlMediaImportDialog(
    packName: String = tr("Paquete", "Pack"),
    isAnimatedPack: Boolean,
    packMaxDurationMs: Long = VideoSpeedConfig.MAX_WHATSAPP_DURATION_MS,
    onDismiss: () -> Unit,
    onImport: (url: String, speedConfig: VideoSpeedConfig, keepAudio: Boolean) -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    var urlText by remember { mutableStateOf("") }
    var keepAudio by remember { mutableStateOf(false) }
    var showDurationInfoDialog by remember { mutableStateOf(false) }
    val detectedPlatform = remember(urlText) {
        UniversalMediaResolver.detectPlatform(urlText.trim())
    }

    if (isAnimatedPack && showDurationInfoDialog) {
        AlertDialog(
            onDismissRequest = { showDurationInfoDialog = false },
            title = {
                Text(
                    text = tr("Limite de duracion de WhatsApp", "WhatsApp duration limit"),
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    fontSize = 16.sp
                )
            },
            text = {
                Text(
                    text = tr(
                        "WhatsApp solo permite stickers animados de hasta 10 segundos (max. 9.6s en la app). Si el video dura mas (incluso horas), solo se descargaran y procesaran sus primeros segundos de forma optimizada. Luego podras ajustar la velocidad al editar el sticker.",
                        "WhatsApp only allows animated stickers up to 10 seconds (max 9.6s in the app). If the video is longer (even hours), only its opening seconds will be downloaded and optimized. You can adjust speed later when editing the sticker."
                    ),
                    fontSize = 13.sp,
                    color = TextSecondary,
                    lineHeight = 18.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { showDurationInfoDialog = false }) {
                    Text(tr("Entendido", "Got it"), color = EmeraldLight, fontWeight = FontWeight.SemiBold)
                }
            },
            containerColor = SurfaceDark
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Link,
                    contentDescription = null,
                    tint = AccentTeal,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = tr("Importar desde enlace", "Import from link"),
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    fontSize = 18.sp
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = tr("Pega un enlace de YouTube, Instagram, TikTok, Twitter / X, Facebook o un archivo directo.", "Paste a link from YouTube, Instagram, TikTok, Twitter / X, Facebook, or a direct file URL."),
                    fontSize = 13.sp,
                    color = TextSecondary
                )

                if (isAnimatedPack) {
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0x22F59E0B),
                            border = BorderStroke(1.dp, Color(0x55F59E0B)),
                            modifier = Modifier.clickable { showDurationInfoDialog = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr("Solo primeros 9.6s", "First 9.6s only"),
                                    fontWeight = FontWeight.SemiBold,
                                    color = WarningAmber,
                                    fontSize = 11.sp
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = tr("Informacion sobre el limite de duracion", "Duration limit info"),
                                    tint = WarningAmber,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    label = { Text(tr("URL de la publicacion o video", "Post or video URL")) },
                    placeholder = { Text("https://youtube.com/..., instagram.com/..., etc.") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = EmeraldPrimary,
                        unfocusedBorderColor = Color(0x44FFFFFF)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = {
                            val clip = clipboardManager.getText()?.text
                            if (!clip.isNullOrBlank()) {
                                urlText = clip.trim()
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = null,
                            tint = AccentTeal,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Pegar del portapapeles", "Paste from clipboard"), color = AccentTeal, fontSize = 12.sp)
                    }
                }

                if (urlText.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CardDark,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val (label, badgeEmoji) = when (detectedPlatform) {
                            SocialPlatform.YOUTUBE -> tr("Detectado: YouTube (Video o Short) con emoji ▶️", "Detected: YouTube (Video or Short) with emoji ▶️") to "▶️"
                            SocialPlatform.INSTAGRAM -> tr("Detectado: Instagram (Reel, Video o Foto) con emoji 📸", "Detected: Instagram (Reel, Video, or Photo) with emoji 📸") to "📸"
                            SocialPlatform.TIKTOK -> tr("Detectado: TikTok (Video o Fotos) con emoji 🎵", "Detected: TikTok (Video or Photos) with emoji 🎵") to "🎵"
                            SocialPlatform.TWITTER -> tr("Detectado: Twitter / X con emoji ✖️", "Detected: Twitter / X with emoji ✖️") to "✖️"
                            SocialPlatform.FACEBOOK -> tr("Detectado: Facebook (Video, Reel o Foto) con emoji 👍", "Detected: Facebook (Video, Reel, or Photo) with emoji 👍") to "👍"
                            SocialPlatform.DIRECT_LINK -> tr("Detectado: Enlace directo a archivo con emoji ✨", "Detected: Direct file link with emoji ✨") to "✨"
                            SocialPlatform.UNKNOWN -> tr("Formato no especifico de red social (se intentara descarga directa)", "No specific social network matched (will try direct download)") to "🔗"
                        }

                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = badgeEmoji, fontSize = 16.sp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                color = TextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                if (isAnimatedPack) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { keepAudio = !keepAudio }
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = keepAudio,
                            onCheckedChange = { keepAudio = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = EmeraldPrimary,
                                uncheckedColor = TextSecondary
                            )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tr("Conservar audio del video", "Keep video audio"),
                            color = TextPrimary,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (urlText.isNotBlank()) {
                        onImport(urlText.trim(), VideoSpeedConfig(), keepAudio)
                    }
                },
                enabled = urlText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
            ) {
                Text(
                    text = tr("Descargar y convertir", "Download & convert"),
                    color = SurfaceDark,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = tr("Cancelar", "Cancel"), color = TextSecondary)
            }
        },
        containerColor = SurfaceDark
    )
}

@Composable
fun AddAnimatedMediaOptionsDialog(
    packName: String = tr("Paquete", "Pack"),
    packMaxDurationMs: Long = VideoSpeedConfig.MAX_WHATSAPP_DURATION_MS,
    onDismiss: () -> Unit,
    onPickGallery: (VideoSpeedConfig, Boolean) -> Unit,
    onImportUrl: () -> Unit,
    onImportTwitter: (() -> Unit)? = null,
    onImportTikTok: (() -> Unit)? = null
) {
    val handleImportUrl = onImportUrl
    var keepVideoAudio by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = tr("Anadir Sticker Animado", "Add Animated Sticker"),
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                fontSize = 18.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardDark,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onDismiss()
                            onPickGallery(VideoSpeedConfig(), keepVideoAudio)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.VideoLibrary,
                            contentDescription = null,
                            tint = AnimatedPurple,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Elegir de la galeria", "Choose from gallery"),
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                fontSize = 14.sp
                            )
                            Text(
                                text = tr("Selecciona videos o GIFs descargados", "Select downloaded videos or GIFs"),
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            FilterChip(
                                selected = keepVideoAudio,
                                onClick = { keepVideoAudio = !keepVideoAudio },
                                label = {
                                    Text(
                                        text = if (keepVideoAudio) tr("Con audio del video", "Keep video audio") else tr("Sin audio", "No audio"),
                                        fontSize = 11.sp
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (keepVideoAudio) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardDark,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onDismiss()
                            handleImportUrl()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            tint = AccentTeal,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = tr("Importar desde enlace (URL)", "Import from link (URL)"),
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                fontSize = 14.sp
                            )
                            Text(
                                text = tr("YouTube, Instagram, TikTok, Twitter / X, Facebook o enlace directo", "YouTube, Instagram, TikTok, Twitter / X, Facebook, or direct link"),
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = tr("Cancelar", "Cancel"), color = TextSecondary)
            }
        },
        containerColor = SurfaceDark
    )
}

@Composable
fun AddStaticMediaOptionsDialog(
    onDismiss: () -> Unit,
    onPickGallery: () -> Unit,
    onImportUrl: () -> Unit,
    onImportTikTok: (() -> Unit)? = null
) {
    val handleImportUrl = onImportUrl

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = tr("Anadir Sticker", "Add Sticker"),
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                fontSize = 18.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardDark,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onDismiss()
                            onPickGallery()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddPhotoAlternate,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = tr("Elegir fotos de la galeria", "Choose photos from gallery"),
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                fontSize = 14.sp
                            )
                            Text(
                                text = tr("Selecciona fotos o imagenes (JPG, PNG, WebP)", "Select photos or images (JPG, PNG, WebP)"),
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardDark,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onDismiss()
                            handleImportUrl()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            tint = AccentTeal,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = tr("Importar desde enlace (URL)", "Import from link (URL)"),
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                fontSize = 14.sp
                            )
                            Text(
                                text = tr("Instagram, TikTok, YouTube, Twitter / X o enlace directo", "Instagram, TikTok, YouTube, Twitter / X, or direct link"),
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = tr("Cancelar", "Cancel"), color = TextSecondary)
            }
        },
        containerColor = SurfaceDark
    )
}

@Composable
fun TwitterImportDialog(
    onDismiss: () -> Unit,
    onImport: (url: String) -> Unit
) {
    UrlMediaImportDialog(
        isAnimatedPack = true,
        onDismiss = onDismiss,
        onImport = { url, _, _ -> onImport(url) }
    )
}

@Composable
fun TikTokImportDialog(
    isAnimatedPack: Boolean,
    onDismiss: () -> Unit,
    onImport: (url: String) -> Unit
) {
    UrlMediaImportDialog(
        isAnimatedPack = isAnimatedPack,
        onDismiss = onDismiss,
        onImport = { url, _, _ -> onImport(url) }
    )
}

@Composable
fun MoveStickerDialog(
    sticker: PackStickerItem,
    sourcePack: StickerPack,
    availablePacks: List<StickerPack>,
    sortOption: PackSortOption = PackSortOption.CREATED_DESC,
    onSelectSortOption: (PackSortOption) -> Unit = {},
    onDismiss: () -> Unit,
    onSelectDestinationPack: (StickerPack) -> Unit,
    onCreateNewPack: (name: String, isAnimated: Boolean) -> Unit
) {
    var showCreateNewDialog by remember { mutableStateOf(false) }
    var newPackName by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }

    if (showCreateNewDialog) {
        AlertDialog(
            onDismissRequest = { showCreateNewDialog = false },
            title = {
                Text(
                    text = tr("Crear Nuevo Paquete", "Create New Pack"),
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Column {
                    Text(
                        text = tr("El nuevo paquete tendra el tipo " + (if (sticker.isAnimated) "Animado" else "Estatico") + " para alojar este sticker.", "The new pack will be " + (if (sticker.isAnimated) "Animated" else "Static") + " to hold this sticker."),
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = newPackName,
                        onValueChange = { newPackName = it },
                        label = { Text(tr("Nombre del paquete", "Pack name")) },
                        placeholder = { Text(tr("Ej: Mis Favoritos", "e.g. My Favorites")) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = EmeraldPrimary,
                            unfocusedBorderColor = Color(0xFF2A3942),
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val nameToUse = newPackName.trim().ifEmpty { tr("Nuevo Pack", "New Pack") }
                        showCreateNewDialog = false
                        onCreateNewPack(nameToUse, sticker.isAnimated)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
                ) {
                    Text(tr("Crear y Mover", "Create & Move"), color = SurfaceDark, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateNewDialog = false }) {
                    Text(tr("Cancelar", "Cancel"), color = TextSecondary)
                }
            },
            containerColor = SurfaceDark
        )
        return
    }

    val eligiblePacks = availablePacks.filter { pack ->
        pack.id != sourcePack.id && pack.isAnimated == sticker.isAnimated
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                    contentDescription = null,
                    tint = Color(0xFF64B5F6),
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.dialog_move_sticker_title),
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    fontSize = 18.sp
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.dialog_move_sticker_desc),
                    fontSize = 13.sp,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))

                // Previsualizacion compacta del sticker a mover
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CardDark, shape = RoundedCornerShape(8.dp))
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(SurfaceDark, shape = RoundedCornerShape(6.dp))
                            .border(1.dp, Color(0x33FFFFFF), shape = RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        TransparencyGrid()
                        AsyncImage(
                            model = sticker.processedSticker.file,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = sticker.name.ifBlank { "Sticker" },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Text(
                            text = tr("Tipo: ${if (sticker.isAnimated) "Animado" else "Estatico"} • ${sticker.processedSticker.formattedSize}", "Type: ${if (sticker.isAnimated) "Animated" else "Static"} • ${sticker.processedSticker.formattedSize}"),
                            fontSize = 11.sp,
                            color = if (sticker.isAnimated) AnimatedPurple else AccentTeal
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (eligiblePacks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("No tienes otros paquetes compatibles (" + (if (sticker.isAnimated) "Animados" else "Estaticos") + "). Puedes crear uno nuevo a continuacion.", "You have no other compatible packs (" + (if (sticker.isAnimated) "Animated" else "Static") + "). You can create a new one below."),
                            fontSize = 12.sp,
                            color = TextSecondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                } else {
                    PackSearchAndSortBar(
                        searchQuery = searchQuery,
                        onSearchQueryChange = { searchQuery = it },
                        sortOption = sortOption,
                        onSelectSortOption = onSelectSortOption
                    )

                    val displayedPacks = remember(eligiblePacks, searchQuery, sortOption) {
                        eligiblePacks.filter {
                            searchQuery.isBlank() || it.name.contains(searchQuery.trim(), ignoreCase = true)
                        }.sortedByOption(sortOption)
                    }

                    if (displayedPacks.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tr("No se encontraron paquetes que coincidan con \"${searchQuery.trim()}\".", "No packs matched \"${searchQuery.trim()}\"."),
                                fontSize = 12.sp,
                                color = TextSecondary,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    } else {
                        val listScrollState = rememberScrollState()
                        LaunchedEffect(sortOption) {
                            listScrollState.scrollTo(0)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp)
                                .verticalScroll(listScrollState)
                        ) {
                            displayedPacks.forEach { targetPack ->
                            val isFull = targetPack.stickers.size >= 30
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clickable(enabled = !isFull) {
                                        onSelectDestinationPack(targetPack)
                                    },
                                shape = RoundedCornerShape(8.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isFull) CardDark.copy(alpha = 0.5f) else CardDark
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (isFull) Color.Transparent else Color(0xFF2A3942)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = targetPack.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = if (isFull) TextSecondary else TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${targetPack.count} / 30 stickers" + if (isFull) tr(" (Lleno)", " (Full)") else "",
                                            fontSize = 11.sp,
                                            color = if (isFull) WarningAmber else EmeraldLight
                                        )
                                    }
                                    if (!isFull) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Send,
                                            contentDescription = null,
                                            tint = EmeraldPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Boton para crear un nuevo paquete y mover alli
                OutlinedButton(
                    onClick = { showCreateNewDialog = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = EmeraldLight),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.AddPhotoAlternate,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("+ Crear Nuevo Paquete Destino", "+ Create New Target Pack"),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = tr("Cancelar", "Cancel"), color = TextSecondary)
            }
        },
        containerColor = SurfaceDark
    )
}


