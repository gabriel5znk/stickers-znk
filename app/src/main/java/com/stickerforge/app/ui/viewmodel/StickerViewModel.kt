package com.stickerforge.app.ui.viewmodel

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stickerforge.app.data.StickerPackRepository
import com.stickerforge.app.domain.ContentsJsonGenerator
import com.stickerforge.app.domain.DiagnosticLogger
import com.stickerforge.app.domain.NoAudioTrackException
import com.stickerforge.app.domain.StickerAudioProcessor
import com.stickerforge.app.domain.ExportResult
import com.stickerforge.app.domain.BackupExportResult
import com.stickerforge.app.domain.BackupImportResult
import com.stickerforge.app.domain.InstagramMediaResolver
import com.stickerforge.app.domain.SocialPlatform
import com.stickerforge.app.domain.StickerPackBackupManager
import com.stickerforge.app.domain.StickerProcessor
import com.stickerforge.app.domain.TikTokMediaResolver
import com.stickerforge.app.domain.TwitterMediaResolver
import com.stickerforge.app.domain.UniversalMediaResolver
import com.stickerforge.app.domain.UniversalMediaResult
import com.stickerforge.app.domain.WhatsAppExporter
import com.stickerforge.app.domain.YouTubeMediaResolver
import com.stickerforge.app.model.CropParameters
import com.stickerforge.app.model.PackStickerItem
import com.stickerforge.app.model.StickerPack
import com.stickerforge.app.model.VideoSpeedConfig
import com.stickerforge.app.provider.StickerPackStorage
import com.stickerforge.app.util.ImageUtils
import com.stickerforge.app.BuildConfig
import com.stickerforge.app.data.AppPreferences
import com.stickerforge.app.data.AppUpdatePreferences
import com.stickerforge.app.domain.AppUpdateInfo
import com.stickerforge.app.domain.AppUpdateManager
import com.stickerforge.app.model.AppLanguage
import com.stickerforge.app.model.PackSortOption
import com.stickerforge.app.model.sortedByOption
import com.stickerforge.app.util.AppLocale
import com.stickerforge.app.util.tr
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class CurrentScreen {
    PACKS_LIST,
    PACK_DETAIL,
    CROP,
    METADATA_REVIEW,
    PREVIEW
}

enum class PackFilter {
    ALL,
    STATIC,
    ANIMATED,
    NOT_EXPORTED
}

data class StickerUiState(
    val currentScreen: CurrentScreen = CurrentScreen.PACKS_LIST,
    val packs: List<StickerPack> = emptyList(),
    val activePackId: String = "",
    val searchQuery: String = "",
    val selectedFilter: PackFilter = PackFilter.ALL,
    val packSortOption: PackSortOption = PackSortOption.CREATED_DESC,
    val appLanguage: AppLanguage = AppLanguage.AUTO,
    val skipDeleteStickerConfirm: Boolean = false,
    val statusMessage: String? = null,
    val editingSticker: PackStickerItem? = null,
    val editingMetadataSticker: PackStickerItem? = null,
    val movingSticker: PackStickerItem? = null,
    val previewingSticker: PackStickerItem? = null,
    val generatedContentsJson: String? = null,
    val savedContentsJsonFile: java.io.File? = null,
    val isLoading: Boolean = false,
    val isProcessing: Boolean = false,
    val processingProgress: String = "",
    val errorMessage: String? = null,
    val warningMessage: String? = null,
    val exportSuccessMessage: String? = null,
    val exportErrorMessage: String? = null,
    val backupSuccessMessage: String? = null,
    val backupErrorMessage: String? = null,
    val lastDiagnosticLog: String? = null,
    val availableUpdate: AppUpdateInfo? = null,
    val isUpdateChecking: Boolean = false,
    val isUpdateDialogVisible: Boolean = false,
    val updateDownloadProgress: Float = 0f,
    val isDownloadingUpdate: Boolean = false,
    val readyToInstallApk: File? = null,
    val updateErrorMessage: String? = null,
    val updateStatusMessage: String? = null,
    val isUpdateIgnored: Boolean = false
) {
    val activePack: StickerPack
        get() = packs.firstOrNull { it.id == activePackId } ?: packs.firstOrNull() ?: StickerPack()

    val filteredPacks: List<StickerPack>
        get() {
            var list = packs
            if (searchQuery.isNotBlank()) {
                val query = searchQuery.trim().lowercase()
                list = list.filter { it.name.lowercase().contains(query) }
            }
            list = when (selectedFilter) {
                PackFilter.ALL -> list
                PackFilter.STATIC -> list.filter { !it.isAnimated }
                PackFilter.ANIMATED -> list.filter { it.isAnimated }
                PackFilter.NOT_EXPORTED -> list.filter { !it.isExportedToWhatsApp }
            }
            return list.sortedByOption(packSortOption)
        }
}

class StickerViewModel(
    private var repository: StickerPackRepository? = null
) : ViewModel() {

    private var appPreferences: AppPreferences? = null
    private var appFilesDir: File? = null
    private val _uiState = MutableStateFlow(StickerUiState())
    val uiState: StateFlow<StickerUiState> = _uiState.asStateFlow()

    private var lastPackCreationTime = 0L
    private var lastAutoUpdateCheckMs = 0L
    private val autoUpdateCheckIntervalMs = 30 * 60 * 1000L

    init {
        repository?.let { loadSavedData(it) }
    }

    fun initRepository(context: Context) {
        if (this.repository != null) return
        val appContext = context.applicationContext
        this.appFilesDir = appContext.filesDir
        val prefs = AppPreferences(appContext)
        this.appPreferences = prefs
        val savedLanguage = prefs.getAppLanguage()
        AppLocale.updateLanguage(savedLanguage)
        _uiState.update {
            it.copy(
                packSortOption = prefs.getPackSortOption(),
                skipDeleteStickerConfirm = prefs.isSkipDeleteStickerConfirm(),
                appLanguage = savedLanguage
            )
        }
        val repo = StickerPackRepository(appContext)
        this.repository = repo
        loadSavedData(repo)
        cleanupStaleCacheFiles(appContext)
        checkForAppUpdate(appContext, isManualCheck = false)
    }

    fun setRepository(repo: StickerPackRepository) {
        this.repository = repo
        loadSavedData(repo)
    }

    private fun loadSavedData(repo: StickerPackRepository) {
        val state = repo.loadPacks()
        if (state != null && state.packs.isNotEmpty()) {
            val activeId = if (!state.activePackId.isNullOrBlank() && state.packs.any { it.id == state.activePackId }) {
                state.activePackId
            } else {
                state.packs.first().id
            }
            _uiState.update { current ->
                current.copy(
                    packs = state.packs,
                    activePackId = activeId
                )
            }
        }
    }

    private fun persistCurrentState() {
        val current = _uiState.value
        repository?.savePacks(current.packs, current.activePackId)
    }

    fun navigateTo(screen: CurrentScreen) {
        _uiState.update { it.copy(currentScreen = screen) }
    }

    fun openPack(packId: String) {
        _uiState.update {
            it.copy(
                activePackId = packId,
                currentScreen = CurrentScreen.PACK_DETAIL
            )
        }
        persistCurrentState()
    }

    fun navigateBackToPacksList() {
        _uiState.update { it.copy(currentScreen = CurrentScreen.PACKS_LIST) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setFilter(filter: PackFilter) {
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    fun setPackSortOption(option: PackSortOption) {
        appPreferences?.setPackSortOption(option)
        _uiState.update { it.copy(packSortOption = option) }
    }

    fun setSkipDeleteStickerConfirm(skip: Boolean) {
        appPreferences?.setSkipDeleteStickerConfirm(skip)
        _uiState.update { it.copy(skipDeleteStickerConfirm = skip) }
    }

    fun setAppLanguage(language: AppLanguage) {
        AppLocale.updateLanguage(language)
        appPreferences?.setAppLanguage(language)
        _uiState.update { it.copy(appLanguage = language) }
    }

    fun resetDeleteStickerConfirm() {
        setSkipDeleteStickerConfirm(false)
        _uiState.update {
            it.copy(
                statusMessage = tr(
                    "Confirmacion al eliminar stickers restablecida",
                    "Sticker deletion confirmation restored"
                )
            )
        }
    }

    fun dismissStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    /**
     * Crea un nuevo paquete con proteccion de rebote (debounce) para evitar bloqueos por clics continuos.
     */
    fun createNewPack(
        name: String = tr("Nuevo Pack", "New Pack"),
        publisher: String = "Stickers ZNK",
        isAnimated: Boolean = false,
        maxDurationMs: Long = 9600L
    ): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastPackCreationTime < 400L) {
            return false
        }
        lastPackCreationTime = now

        val trimmedName = name.trim().ifEmpty {
            val count = _uiState.value.packs.size + 1
            "Pack $count"
        }
        val trimmedPublisher = publisher.trim().ifEmpty { "Stickers ZNK" }

        val newPack = StickerPack(
            id = UUID.randomUUID().toString(),
            name = trimmedName,
            publisher = trimmedPublisher,
            isAnimated = isAnimated,
            maxDurationMs = maxDurationMs.coerceIn(1000L, 9600L)
        )
        _uiState.update { state ->
            state.copy(
                packs = state.packs + newPack,
                activePackId = newPack.id,
                currentScreen = CurrentScreen.PACK_DETAIL
            )
        }
        persistCurrentState()
        return true
    }

    fun deletePack(packId: String) {
        _uiState.value.packs.firstOrNull { it.id == packId }?.let { deletePackFiles(it) }
        _uiState.update { state ->
            val updatedPacks = state.packs.filterNot { it.id == packId }
            val nextActiveId = if (state.activePackId == packId) {
                updatedPacks.firstOrNull()?.id ?: ""
            } else {
                state.activePackId
            }
            state.copy(
                packs = updatedPacks,
                activePackId = nextActiveId,
                currentScreen = if (updatedPacks.isEmpty() || state.activePackId == packId) CurrentScreen.PACKS_LIST else state.currentScreen
            )
        }
        persistCurrentState()
    }

    fun deletePacks(packIds: Set<String>) {
        if (packIds.isEmpty()) return
        _uiState.value.packs.filter { it.id in packIds }.forEach { pack ->
            deletePackFiles(pack)
        }
        _uiState.update { state ->
            val updatedPacks = state.packs.filterNot { it.id in packIds }
            val nextActiveId = if (state.activePackId in packIds) {
                updatedPacks.firstOrNull()?.id ?: ""
            } else {
                state.activePackId
            }
            state.copy(
                packs = updatedPacks,
                activePackId = nextActiveId,
                currentScreen = if (updatedPacks.isEmpty() || state.activePackId in packIds) CurrentScreen.PACKS_LIST else state.currentScreen,
                statusMessage = tr("${packIds.size} paquete(s) eliminados", "${packIds.size} pack(s) deleted")
            )
        }
        persistCurrentState()
    }

    fun batchUpdatePacks(packIds: Set<String>, newName: String?, newPublisher: String?) {
        if (packIds.isEmpty()) return
        val trimmedName = newName?.trim()?.takeIf { it.isNotEmpty() }
        val trimmedPublisher = newPublisher?.trim()?.takeIf { it.isNotEmpty() }
        if (trimmedName == null && trimmedPublisher == null) return

        val now = System.currentTimeMillis()
        _uiState.update { state ->
            val updated = state.packs.map { pack ->
                if (pack.id in packIds) {
                    pack.copy(
                        name = trimmedName ?: pack.name,
                        publisher = trimmedPublisher ?: pack.publisher,
                        imageDataVersion = pack.nextImageDataVersion(),
                        updatedAt = now
                    )
                } else pack
            }
            state.copy(
                packs = updated,
                statusMessage = tr("${packIds.size} paquete(s) actualizados", "${packIds.size} pack(s) updated")
            )
        }
        persistCurrentState()
    }

    fun updatePackDetails(packId: String, newName: String, newPublisher: String) {
        val trimmedName = newName.trim()
        val trimmedPublisher = newPublisher.trim().ifEmpty { "Stickers ZNK" }
        _uiState.update { state ->
            val updated = state.packs.map { pack ->
                if (pack.id == packId) {
                    pack.copy(
                        name = trimmedName.ifEmpty { pack.name },
                        publisher = trimmedPublisher,
                        imageDataVersion = pack.nextImageDataVersion(),
                        updatedAt = System.currentTimeMillis()
                    )
                } else pack
            }
            state.copy(packs = updated)
        }
        persistCurrentState()
    }

    fun updatePackName(packId: String, newName: String) {
        val currentPublisher = _uiState.value.packs.firstOrNull { it.id == packId }?.publisher ?: "Stickers ZNK"
        updatePackDetails(packId, newName, currentPublisher)
    }

    /**
     * Anade multiples imagenes al paquete activo.
     * Valida limites (max 30) y verifica compatibilidad estricta con el tipo de paquete (animado vs estatico).
     */
    fun addImagesToActivePack(
        contentResolver: ContentResolver,
        context: Context,
        uris: List<Uri>,
        speedConfig: VideoSpeedConfig = VideoSpeedConfig(),
        keepAudio: Boolean = false
    ) {
        if (uris.isEmpty()) return
        if (_uiState.value.isProcessing) {
            _uiState.update { it.copy(warningMessage = tr("Ya hay un procesamiento en curso. Espera a que termine.", "Processing is already in progress. Please wait.")) }
            return
        }

        val activePack = _uiState.value.activePack
        val currentCount = activePack.realCount
        val availableSlots = (30 - currentCount).coerceAtLeast(0)

        if (availableSlots <= 0) {
            _uiState.update {
                it.copy(errorMessage = tr("El paquete ya alcanzo el maximo de 30 stickers permitido por WhatsApp.", "This pack already reached WhatsApp's maximum of 30 stickers."))
            }
            return
        }

        val toProcessUris = uris.take(availableSlots)
        val omittedCount = uris.size - toProcessUris.size

        _uiState.update {
            it.copy(
                isProcessing = true,
                errorMessage = null,
                warningMessage = if (omittedCount > 0) tr("Solo se agregaron los primeros $availableSlots stickers para respetar el limite maximo de 30.", "Only the first $availableSlots stickers were added to stay within the 30-sticker limit.") else null
            )
        }

        viewModelScope.launch {
            val inspectedItems = withContext(Dispatchers.IO) {
                toProcessUris.mapNotNull { uri ->
                    val metadata = ImageUtils.extractMetadata(contentResolver, uri)
                    if (metadata != null) Pair(uri, metadata.isAnimated) else null
                }
            }

            if (inspectedItems.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        errorMessage = tr("No se pudieron leer las imagenes seleccionadas.", "Could not read the selected images.")
                    )
                }
                return@launch
            }

            // Validacion de no mezclar dentro de la misma seleccion
            val hasAnimatedInSelection = inspectedItems.any { it.second }
            val hasStaticInSelection = inspectedItems.any { !it.second }

            if (hasAnimatedInSelection && hasStaticInSelection) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        errorMessage = tr("No se pueden mezclar stickers animados y estaticos en el mismo paquete de WhatsApp.", "Animated and static stickers cannot be mixed in the same WhatsApp pack.")
                    )
                }
                return@launch
            }

            val selectionIsAnimated = hasAnimatedInSelection

            // Verificacion estricta de coherencia con el tipo de paquete definido
            if (activePack.isAnimated != selectionIsAnimated) {
                val errorMsg = if (activePack.isAnimated) {
                    tr("Este paquete es de tipo animado. Solo se permiten stickers animados (WebP animado / GIF).", "This is an animated pack. Only animated stickers (animated WebP / GIF) are allowed.")
                } else {
                    tr("Este paquete es de tipo estatico. No se permiten stickers animados.", "This is a static pack. Animated stickers are not allowed.")
                }
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        errorMessage = errorMsg
                    )
                }
                return@launch
            }

            // Procesar cada imagen con escala FIT (bordes transparentes preservados)
            val processedItems = mutableListOf<PackStickerItem>()
            withContext(Dispatchers.IO) {
                for (item in inspectedItems) {
                    val uri = item.first
                    val isAnim = item.second
                    val defaultCrop = CropParameters()
                    val processed = StickerProcessor.processImage(
                        context = context,
                        sourceUri = uri,
                        cropParameters = defaultCrop,
                        isAnimated = isAnim,
                        speedConfig = speedConfig,
                        packMaxDurationMs = activePack.effectiveMaxDurationMs
                    )
                    if (processed != null) {
                        val baseFile = preserveMediaSourceFile(context, uri, processed.file, isAnim)
                        val extractedAudio = if (keepAudio && isAnim) {
                            val audioSourceUri = if (baseFile != null && baseFile.exists() && baseFile.extension.equals("mp4", ignoreCase = true)) {
                                Uri.fromFile(baseFile)
                            } else {
                                uri
                            }
                            extractAndSyncAnimatedAudio(
                                context = context,
                                mediaSourceUri = audioSourceUri,
                                webpFile = processed.file,
                                fallbackMaxDurationMs = activePack.effectiveMaxDurationMs,
                                speedConfig = speedConfig
                            )
                        } else {
                            null
                        }

                        processedItems.add(
                            PackStickerItem(
                                sourceUri = if (baseFile != null && baseFile.exists()) Uri.fromFile(baseFile) else uri,
                                processedSticker = processed,
                                cropParams = defaultCrop,
                                isAnimated = isAnim,
                                soundFile = extractedAudio?.file,
                                soundDurationMs = extractedAudio?.durationMs ?: 0L,
                                soundSizeBytes = extractedAudio?.sizeBytes ?: 0L
                            )
                        )
                    }
                }
            }

            _uiState.update { state ->
                val currentActive = state.activePack
                val updatedRealStickers = currentActive.realStickers + processedItems
                val interimPack = currentActive.copy(
                    stickers = updatedRealStickers,
                    imageDataVersion = currentActive.nextImageDataVersion(),
                    updatedAt = System.currentTimeMillis()
                )
                val balancedPack = balancePlaceholders(context, interimPack)
                val updatedPacks = state.packs.map { p ->
                    if (p.id == balancedPack.id) balancedPack else p
                }
                state.copy(
                    isProcessing = false,
                    packs = updatedPacks
                )
            }
            persistCurrentState()
        }
    }

    /**
     * Descarga y anade un medio desde cualquier enlace admitido (YouTube, Instagram, TikTok, Twitter/X o enlace directo)
     * al paquete activo, asociando automaticamente el emoji correspondiente de la plataforma (▶️, 📸, 🎵, ✖️, ✨)
     * y las palabras clave de busqueda correspondientes.
     */
    fun addUrlMediaToActivePack(
        context: Context,
        url: String,
        speedConfig: VideoSpeedConfig = VideoSpeedConfig(),
        keepAudio: Boolean = false,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (_uiState.value.isProcessing) {
            val msg = tr("Ya hay un procesamiento en curso. Espera a que termine.", "Processing is already in progress. Please wait.")
            _uiState.update { it.copy(warningMessage = msg) }
            onError(msg)
            return
        }
        val currentPack = _uiState.value.activePack
        val availableSlots = (30 - currentPack.realCount).coerceAtLeast(0)
        if (availableSlots <= 0) {
            val msg = tr("El paquete ya alcanzo el maximo de 30 stickers permitido por WhatsApp.", "This pack already reached WhatsApp's maximum of 30 stickers.")
            _uiState.update { it.copy(errorMessage = msg) }
            onError(msg)
            return
        }

        DiagnosticLogger.clear()
        val detectedPlatform = UniversalMediaResolver.detectPlatform(url)
        _uiState.update {
            it.copy(
                isProcessing = true,
                processingProgress = tr("Descargando medio de ${detectedPlatform.localizedName()}...", "Downloading media from ${detectedPlatform.localizedName()}..."),
                lastDiagnosticLog = null
            )
        }

        viewModelScope.launch {
            var downloadedMediaFile: File? = null
            try {
                val mediaResult = withContext(Dispatchers.IO) {
                    UniversalMediaResolver.resolveAndDownload(context, url, speedConfig)
                }
                downloadedMediaFile = mediaResult.file

                val willBeAnimated = mediaResult.isVideo && currentPack.isAnimated
                _uiState.update {
                    it.copy(
                        processingProgress = if (willBeAnimated)
                            tr("Convirtiendo a sticker animado WebP...", "Converting to animated WebP sticker...")
                        else
                            tr("Convirtiendo a sticker estatico WebP...", "Converting to static WebP sticker...")
                    )
                }

                val processed = withContext(Dispatchers.IO) {
                    StickerProcessor.processImage(
                        context = context,
                        sourceUri = Uri.fromFile(mediaResult.file),
                        cropParameters = CropParameters(),
                        isAnimated = willBeAnimated,
                        speedConfig = speedConfig,
                        packMaxDurationMs = currentPack.effectiveMaxDurationMs
                    )
                }

                if (processed != null) {
                    val baseDefaultName = when {
                        !mediaResult.username.isNullOrBlank() -> "${mediaResult.platform.localizedName()} @${mediaResult.username}"
                        !mediaResult.title.isNullOrBlank() -> "${mediaResult.platform.localizedName()} ${mediaResult.title.take(24)}".trim()
                        else -> "${mediaResult.platform.localizedName()} Sticker ${currentPack.count + 1}"
                    }
                    val defaultName = "$baseDefaultName URL=${url.trim()}"

                    val defaultAccessibility = buildString {
                        append(mediaResult.platform.displayName.lowercase())
                        append(" ")
                        append(mediaResult.defaultEmoji)
                        if (!mediaResult.username.isNullOrBlank()) {
                            append(" @${mediaResult.username}")
                        }
                        if (!mediaResult.title.isNullOrBlank()) {
                            append(" ${mediaResult.title.take(60)}")
                        }
                    }.trim().take(125)

                    val extractedAudio = if (keepAudio && willBeAnimated) {
                        extractAndSyncAnimatedAudio(
                            context = context,
                            mediaSourceUri = Uri.fromFile(mediaResult.file),
                            webpFile = processed.file,
                            fallbackMaxDurationMs = currentPack.effectiveMaxDurationMs,
                            speedConfig = speedConfig
                        )
                    } else {
                        null
                    }
                    val baseFile = withContext(Dispatchers.IO) {
                        preserveMediaSourceFile(context, Uri.fromFile(mediaResult.file), processed.file, willBeAnimated)
                    }
                    try { mediaResult.file.delete() } catch (ignored: Exception) {}

                    val newItem = PackStickerItem(
                        sourceUri = if (baseFile != null && baseFile.exists()) Uri.fromFile(baseFile) else processed.uri,
                        processedSticker = processed,
                        isAnimated = willBeAnimated,
                        name = defaultName,
                        emojis = listOf(mediaResult.defaultEmoji),
                        accessibilityText = defaultAccessibility,
                        soundFile = extractedAudio?.file,
                        soundDurationMs = extractedAudio?.durationMs ?: 0L,
                        soundSizeBytes = extractedAudio?.sizeBytes ?: 0L
                    )

                    _uiState.update { state ->
                        val currentActive = state.activePack
                        val updatedRealStickers = currentActive.realStickers + newItem
                        val interimPack = currentActive.copy(
                            stickers = updatedRealStickers,
                            imageDataVersion = currentActive.nextImageDataVersion(),
                            updatedAt = System.currentTimeMillis()
                        )
                        val balancedPack = balancePlaceholders(context, interimPack)
                        val updatedPacks = state.packs.map { p ->
                            if (p.id == balancedPack.id) balancedPack else p
                        }
                        state.copy(
                            isProcessing = false,
                            processingProgress = "",
                            packs = updatedPacks,
                            lastDiagnosticLog = null
                        )
                    }
                    persistCurrentState()
                    onSuccess()
                } else {
                    val diagLog = DiagnosticLogger.getLog()
                    android.util.Log.e("StickerViewModel", "Fallo al procesar medio de ${mediaResult.platform.displayName}: archivo=${mediaResult.file.name}, tamano=${mediaResult.file.length()}")
                    val msg = tr("No se pudo procesar el video de ${mediaResult.platform.localizedName()}. Si es un video de muy larga duracion, es posible que su formato requiera el archivo completo. Intenta con un clip mas corto o mediante YouTube.", "Could not process the video from ${mediaResult.platform.localizedName()}. Long videos may require the full file. Try a shorter clip or YouTube.")
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            processingProgress = "",
                            errorMessage = msg,
                            lastDiagnosticLog = diagLog
                        )
                    }
                    onError(msg)
                }
            } catch (e: Exception) {
                val diagLog = DiagnosticLogger.getLog()
                android.util.Log.e("StickerViewModel", "Error al descargar o procesar medio desde enlace: ${e.message}", e)
                val rawMsg = e.message ?: ""
                val msg = when {
                    rawMsg.contains("50 MB", ignoreCase = true) || rawMsg.contains("demasiado largo", ignoreCase = true) || rawMsg.contains("extenso", ignoreCase = true) ->
                        tr("El video es demasiado extenso para procesarse directamente. Para videos de larga duracion, se recomienda usar enlaces de YouTube o un archivo mas corto.", "The video is too long to process directly. For long videos, try a YouTube link or a shorter file.")
                    rawMsg.isNotBlank() -> rawMsg
                    else -> tr("Error al descargar o procesar el contenido desde el enlace.", "Error downloading or processing content from the link.")
                }
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        processingProgress = "",
                        errorMessage = msg,
                        lastDiagnosticLog = diagLog
                    )
                }
                onError(msg)
            } finally {
                try { downloadedMediaFile?.delete() } catch (_: Exception) {}
            }
        }
    }

    /**
     * Mantiene retrocompatibilidad delegando en addUrlMediaToActivePack.
     */
    fun addTwitterMediaToActivePack(
        context: Context,
        url: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        addUrlMediaToActivePack(context = context, url = url, onSuccess = onSuccess, onError = onError)
    }

    /**
     * Mantiene retrocompatibilidad delegando en addUrlMediaToActivePack.
     */
    fun addTikTokMediaToActivePack(
        context: Context,
        url: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        addUrlMediaToActivePack(context = context, url = url, onSuccess = onSuccess, onError = onError)
    }

    fun clearDiagnosticLog() {
        _uiState.update { it.copy(lastDiagnosticLog = null) }
    }

    fun startEditingSticker(sticker: PackStickerItem) {
        if (_uiState.value.isProcessing) {
            _uiState.update {
                it.copy(warningMessage = tr("Espera a que termine el procesamiento actual antes de editar otro sticker.", "Wait for current processing to finish before editing another sticker."))
            }
            return
        }
        _uiState.update {
            it.copy(
                editingSticker = sticker,
                currentScreen = CurrentScreen.CROP
            )
        }
    }

    fun saveEditedCrop(
        context: Context,
        newCropParameters: CropParameters,
        speedConfig: VideoSpeedConfig = VideoSpeedConfig()
    ) {
        if (_uiState.value.isProcessing) {
            _uiState.update {
                it.copy(warningMessage = tr("Ya hay un guardado o procesamiento en curso.", "A save or processing operation is already in progress."))
            }
            return
        }
        val currentSticker = _uiState.value.editingSticker ?: return
        val packMaxDurationMs = _uiState.value.activePack.effectiveMaxDurationMs

        _uiState.update { it.copy(isProcessing = true, errorMessage = null) }

        viewModelScope.launch {
            try {
                val stickersDir = File(context.filesDir, "stickers").apply { if (!exists()) mkdirs() }

                val sourceUriToUse = resolveEditableSourceUri(context, currentSticker, stickersDir)

                val reprocessed = withContext(Dispatchers.IO) {
                    StickerProcessor.processImage(
                        context = context,
                        sourceUri = sourceUriToUse,
                        cropParameters = newCropParameters,
                        isAnimated = currentSticker.isAnimated,
                        speedConfig = speedConfig,
                        packMaxDurationMs = packMaxDurationMs
                    )
                }

                if (reprocessed != null) {
                    var updatedSoundFile = currentSticker.soundFile
                    var updatedSoundDurationMs = currentSticker.soundDurationMs
                    var updatedSoundSizeBytes = currentSticker.soundSizeBytes
                    var oldSoundToDelete: File? = null

                    if (currentSticker.isAnimated && currentSticker.hasSound) {
                        val localSourceFile = if (sourceUriToUse.scheme == "file" && sourceUriToUse.path != null) {
                            File(sourceUriToUse.path!!)
                        } else null
                        val isVideoSource = localSourceFile?.exists() == true &&
                            !localSourceFile.extension.equals("webp", ignoreCase = true) &&
                            !localSourceFile.extension.equals("gif", ignoreCase = true)

                        val reSyncedFromSource = if (isVideoSource) {
                            extractAndSyncAnimatedAudio(
                                context = context,
                                mediaSourceUri = sourceUriToUse,
                                webpFile = reprocessed.file,
                                fallbackMaxDurationMs = packMaxDurationMs,
                                speedConfig = speedConfig
                            )
                        } else {
                            null
                        }

                        if (reSyncedFromSource != null) {
                            oldSoundToDelete = currentSticker.soundFile
                            updatedSoundFile = reSyncedFromSource.file
                            updatedSoundDurationMs = reSyncedFromSource.durationMs
                            updatedSoundSizeBytes = reSyncedFromSource.sizeBytes
                        } else {
                            val existingSound = currentSticker.soundFile
                            if (existingSound != null && existingSound.exists()) {
                                val reSyncedExisting = extractAndSyncAnimatedAudio(
                                    context = context,
                                    mediaSourceUri = Uri.fromFile(existingSound),
                                    webpFile = reprocessed.file,
                                    fallbackMaxDurationMs = packMaxDurationMs,
                                    speedConfig = VideoSpeedConfig()
                                )
                                if (reSyncedExisting != null) {
                                    oldSoundToDelete = existingSound
                                    updatedSoundFile = reSyncedExisting.file
                                    updatedSoundDurationMs = reSyncedExisting.durationMs
                                    updatedSoundSizeBytes = reSyncedExisting.sizeBytes
                                }
                            }
                        }
                    }

                    _uiState.update { state ->
                        val activePack = state.activePack
                        val updatedStickers = activePack.stickers.map { item ->
                            if (item.id == currentSticker.id) {
                                item.copy(
                                    sourceUri = sourceUriToUse,
                                    processedSticker = reprocessed.copy(sizeBytes = reprocessed.file.length()),
                                    cropParams = newCropParameters,
                                    soundFile = updatedSoundFile,
                                    soundDurationMs = updatedSoundDurationMs,
                                    soundSizeBytes = updatedSoundSizeBytes
                                )
                            } else {
                                item
                            }
                        }
                        val updatedPack = activePack.copy(
                            stickers = updatedStickers,
                            imageDataVersion = activePack.nextImageDataVersion(),
                            updatedAt = System.currentTimeMillis()
                        )
                        val updatedPacks = state.packs.map { p ->
                            if (p.id == updatedPack.id) updatedPack else p
                        }
                        state.copy(
                            isProcessing = false,
                            editingSticker = null,
                            packs = updatedPacks,
                            currentScreen = CurrentScreen.PACK_DETAIL
                        )
                    }
                    if (oldSoundToDelete != null && oldSoundToDelete.absolutePath != updatedSoundFile?.absolutePath) {
                        StickerAudioProcessor.deleteAudioFile(oldSoundToDelete)
                    }
                    val oldProcessedFile = currentSticker.processedSticker.file
                    if (oldProcessedFile.absolutePath != reprocessed.file.absolutePath) {
                        val isReferencedElsewhere = _uiState.value.packs.any { p ->
                            p.stickers.any { s ->
                                s.processedSticker.file.absolutePath == oldProcessedFile.absolutePath ||
                                    s.sourceUri.path == oldProcessedFile.absolutePath
                            }
                        }
                        if (!isReferencedElsewhere) {
                            try { if (oldProcessedFile.exists()) oldProcessedFile.delete() } catch (_: Exception) {}
                        }
                    }
                    persistCurrentState()
                } else {
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            errorMessage = tr("Error al actualizar el recorte del sticker.", "Error updating sticker crop.")
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        errorMessage = e.message ?: tr("Error inesperado al guardar el recorte.", "Unexpected error saving crop.")
                    )
                }
            } finally {
                if (_uiState.value.isProcessing) {
                    _uiState.update { it.copy(isProcessing = false) }
                }
            }
        }
    }

    fun cancelEditingSticker() {
        if (_uiState.value.isProcessing) return
        _uiState.update {
            it.copy(
                editingSticker = null,
                currentScreen = CurrentScreen.PACK_DETAIL
            )
        }
    }

    fun removeStickerFromActivePack(stickerId: String, context: Context? = null) {
        val removedSticker = _uiState.value.activePack.stickers.firstOrNull { it.id == stickerId }
        if (removedSticker != null) {
            deleteStickerSourceFile(removedSticker)
        }
        _uiState.update { state ->
            val activePack = state.activePack
            val remainingStickers = activePack.stickers.filterNot { it.id == stickerId }
            val interimPack = activePack.copy(
                stickers = remainingStickers,
                imageDataVersion = activePack.nextImageDataVersion(),
                updatedAt = System.currentTimeMillis()
            )
            val balancedPack = if (context != null) {
                balancePlaceholders(context, interimPack)
            } else {
                val reals = remainingStickers.filter { !it.isPlaceholder }
                if (reals.isEmpty()) interimPack.copy(stickers = emptyList()) else interimPack
            }
            val updatedPacks = state.packs.map { p ->
                if (p.id == balancedPack.id) balancedPack else p
            }
            state.copy(packs = updatedPacks)
        }
        persistCurrentState()
    }

    fun startMovingSticker(sticker: PackStickerItem) {
        _uiState.update { it.copy(movingSticker = sticker) }
    }

    fun dismissMovingSticker() {
        _uiState.update { it.copy(movingSticker = null) }
    }

    /**
     * Mueve un sticker desde su paquete actual a un paquete destino,
     * validando compatibilidad de tipo (estatico/animado) y limites (maximo 30).
     */
    fun moveStickerToPack(
        sticker: PackStickerItem,
        fromPackId: String,
        toPackId: String,
        context: Context? = null,
        onSuccess: (destinationPackName: String) -> Unit = {},
        onError: (String) -> Unit = {}
    ): Boolean {
        val state = _uiState.value
        val fromPack = state.packs.firstOrNull { it.id == fromPackId }
        val toPack = state.packs.firstOrNull { it.id == toPackId }

        if (fromPack == null || toPack == null) {
            val err = tr("Paquete no encontrado.", "Pack not found.")
            _uiState.update { it.copy(errorMessage = err, movingSticker = null) }
            onError(err)
            return false
        }

        if (fromPack.id == toPack.id) {
            _uiState.update { it.copy(movingSticker = null) }
            return true
        }

        if (toPack.realCount >= 30) {
            val err = tr("El paquete destino ya tiene el maximo permitido de 30 stickers.", "Target pack already has the maximum of 30 stickers.")
            _uiState.update { it.copy(errorMessage = err, movingSticker = null) }
            onError(err)
            return false
        }

        if (sticker.isAnimated != toPack.isAnimated) {
            val err = if (sticker.isAnimated) {
                tr("No se puede mover un sticker animado a un paquete estatico.", "Cannot move an animated sticker to a static pack.")
            } else {
                tr("No se puede mover un sticker estatico a un paquete animado.", "Cannot move a static sticker to an animated pack.")
            }
            _uiState.update { it.copy(errorMessage = err, movingSticker = null) }
            onError(err)
            return false
        }

        _uiState.update { currentState ->
            val now = System.currentTimeMillis()
            val updatedFromPack = fromPack.copy(
                stickers = fromPack.realStickers.filterNot { it.id == sticker.id },
                imageDataVersion = fromPack.nextImageDataVersion(),
                updatedAt = now
            )
            val updatedToPack = toPack.copy(
                stickers = toPack.realStickers + sticker,
                imageDataVersion = toPack.nextImageDataVersion(),
                updatedAt = now
            )
            val balancedFrom = if (context != null) balancePlaceholders(context, updatedFromPack) else updatedFromPack
            val balancedTo = if (context != null) balancePlaceholders(context, updatedToPack) else updatedToPack

            val updatedPacks = currentState.packs.map { p ->
                when (p.id) {
                    balancedFrom.id -> balancedFrom
                    balancedTo.id -> balancedTo
                    else -> p
                }
            }
            currentState.copy(
                packs = updatedPacks,
                movingSticker = null
            )
        }
        persistCurrentState()
        onSuccess(toPack.name)
        return true
    }

    /**
     * Procesa y anade imagenes directamente a cualquier paquete especificado (por id).
     */
    fun addImagesToPack(
        context: Context,
        targetPackId: String,
        uris: List<Uri>,
        speedConfig: VideoSpeedConfig = VideoSpeedConfig(),
        keepAudio: Boolean = false
    ) {
        if (uris.isEmpty()) return
        if (_uiState.value.isProcessing) {
            _uiState.update { it.copy(warningMessage = tr("Ya hay un procesamiento en curso. Espera a que termine.", "Processing is already in progress. Please wait.")) }
            return
        }

        val state = _uiState.value
        val pack = state.packs.firstOrNull { it.id == targetPackId } ?: return
        val availableSlots = (30 - pack.realCount).coerceAtLeast(0)
        if (availableSlots <= 0) {
            _uiState.update {
                it.copy(errorMessage = tr("El paquete ya alcanzo el maximo de 30 stickers permitido por WhatsApp.", "This pack already reached WhatsApp's maximum of 30 stickers."))
            }
            return
        }

        val urisToProcess = uris.take(availableSlots)
        _uiState.update { it.copy(isProcessing = true, errorMessage = null) }

        viewModelScope.launch {
            val inspectedItems = withContext(Dispatchers.IO) {
                urisToProcess.mapNotNull { uri ->
                    val metadata = ImageUtils.extractMetadata(context.contentResolver, uri)
                    if (metadata != null) Pair(uri, metadata.isAnimated) else null
                }
            }

            val hasAnimated = inspectedItems.any { it.second }
            val hasStatic = inspectedItems.any { !it.second }

            if (!pack.isAnimated && hasAnimated) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        errorMessage = tr("Este paquete es de tipo estatico. No se permiten stickers animados.", "This is a static pack. Animated stickers are not allowed.")
                    )
                }
                return@launch
            }
            if (pack.isAnimated && hasStatic) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        errorMessage = tr("Este paquete es de tipo animado. Solo se permiten stickers animados.", "This is an animated pack. Only animated stickers are allowed.")
                    )
                }
                return@launch
            }

            val processedItems = mutableListOf<PackStickerItem>()
            withContext(Dispatchers.IO) {
                for (item in inspectedItems) {
                    val uri = item.first
                    val isAnim = item.second
                    val defaultCrop = CropParameters()
                    val processed = StickerProcessor.processImage(
                        context = context,
                        sourceUri = uri,
                        cropParameters = defaultCrop,
                        isAnimated = isAnim,
                        speedConfig = speedConfig,
                        packMaxDurationMs = pack.effectiveMaxDurationMs
                    )
                    if (processed != null) {
                        val baseFile = preserveMediaSourceFile(context, uri, processed.file, isAnim)
                        val extractedAudio = if (keepAudio && isAnim) {
                            val audioSourceUri = if (baseFile != null && baseFile.exists() && baseFile.extension.equals("mp4", ignoreCase = true)) {
                                Uri.fromFile(baseFile)
                            } else {
                                uri
                            }
                            extractAndSyncAnimatedAudio(
                                context = context,
                                mediaSourceUri = audioSourceUri,
                                webpFile = processed.file,
                                fallbackMaxDurationMs = pack.effectiveMaxDurationMs,
                                speedConfig = speedConfig
                            )
                        } else {
                            null
                        }
                        processedItems.add(
                            PackStickerItem(
                                sourceUri = if (baseFile != null && baseFile.exists()) Uri.fromFile(baseFile) else uri,
                                processedSticker = processed,
                                cropParams = defaultCrop,
                                isAnimated = isAnim,
                                soundFile = extractedAudio?.file,
                                soundDurationMs = extractedAudio?.durationMs ?: 0L,
                                soundSizeBytes = extractedAudio?.sizeBytes ?: 0L
                            )
                        )
                    }
                }
            }

            _uiState.update { currentState ->
                val currentTarget = currentState.packs.firstOrNull { it.id == targetPackId }
                if (currentTarget != null) {
                    val updatedReal = currentTarget.realStickers + processedItems
                    val interimPack = currentTarget.copy(
                        stickers = updatedReal,
                        imageDataVersion = currentTarget.nextImageDataVersion(),
                        updatedAt = System.currentTimeMillis()
                    )
                    val balancedPack = balancePlaceholders(context, interimPack)
                    val updatedPacks = currentState.packs.map { p ->
                        if (p.id == balancedPack.id) balancedPack else p
                    }
                    currentState.copy(
                        isProcessing = false,
                        packs = updatedPacks,
                        activePackId = balancedPack.id,
                        currentScreen = CurrentScreen.PACK_DETAIL
                    )
                } else {
                    currentState.copy(isProcessing = false)
                }
            }
            persistCurrentState()
        }
    }

    /**
     * Descarga y anade un medio de red social o enlace directo a un paquete especifico (por id).
     */
    fun addUrlMediaToPack(
        context: Context,
        targetPackId: String,
        url: String,
        speedConfig: VideoSpeedConfig = VideoSpeedConfig(),
        keepAudio: Boolean = false,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (_uiState.value.isProcessing) {
            val msg = tr("Ya hay un procesamiento en curso. Espera a que termine.", "Processing is already in progress. Please wait.")
            _uiState.update { it.copy(warningMessage = msg) }
            onError(msg)
            return
        }
        val state = _uiState.value
        val pack = state.packs.firstOrNull { it.id == targetPackId }
        if (pack == null) {
            val msg = tr("Paquete no encontrado.", "Pack not found.")
            _uiState.update { it.copy(errorMessage = msg) }
            onError(msg)
            return
        }

        val availableSlots = (30 - pack.realCount).coerceAtLeast(0)
        if (availableSlots <= 0) {
            val msg = tr("El paquete ya alcanzo el maximo de 30 stickers permitido por WhatsApp.", "This pack already reached WhatsApp's maximum of 30 stickers.")
            _uiState.update { it.copy(errorMessage = msg) }
            onError(msg)
            return
        }

        DiagnosticLogger.clear()
        val detectedPlatform = UniversalMediaResolver.detectPlatform(url)
        _uiState.update {
            it.copy(
                isProcessing = true,
                processingProgress = tr("Descargando medio de ${detectedPlatform.localizedName()}...", "Downloading media from ${detectedPlatform.localizedName()}..."),
                lastDiagnosticLog = null
            )
        }

        viewModelScope.launch {
            var downloadedMediaFile: File? = null
            try {
                val mediaResult = withContext(Dispatchers.IO) {
                    UniversalMediaResolver.resolveAndDownload(context, url, speedConfig)
                }
                downloadedMediaFile = mediaResult.file

                val willBeAnimated = mediaResult.isVideo && pack.isAnimated
                _uiState.update {
                    it.copy(
                        processingProgress = if (willBeAnimated)
                            tr("Convirtiendo a sticker animado WebP...", "Converting to animated WebP sticker...")
                        else
                            tr("Convirtiendo a sticker estatico WebP...", "Converting to static WebP sticker...")
                    )
                }

                val processed = withContext(Dispatchers.IO) {
                    StickerProcessor.processImage(
                        context = context,
                        sourceUri = Uri.fromFile(mediaResult.file),
                        cropParameters = CropParameters(),
                        isAnimated = willBeAnimated,
                        speedConfig = speedConfig,
                        packMaxDurationMs = pack.effectiveMaxDurationMs
                    )
                }

                if (processed != null) {
                    val baseDefaultName = when {
                        !mediaResult.username.isNullOrBlank() -> "${mediaResult.platform.localizedName()} @${mediaResult.username}"
                        !mediaResult.title.isNullOrBlank() -> "${mediaResult.platform.localizedName()} ${mediaResult.title.take(24)}".trim()
                        else -> "${mediaResult.platform.localizedName()} Sticker ${pack.count + 1}"
                    }
                    val defaultName = "$baseDefaultName URL=${url.trim()}"

                    val defaultAccessibility = buildString {
                        append(mediaResult.platform.displayName.lowercase())
                        append(" ")
                        append(mediaResult.defaultEmoji)
                        if (!mediaResult.username.isNullOrBlank()) {
                            append(" @${mediaResult.username}")
                        }
                        if (!mediaResult.title.isNullOrBlank()) {
                            append(" ${mediaResult.title.take(60)}")
                        }
                    }.trim().take(125)

                    val extractedAudio = if (keepAudio && willBeAnimated) {
                        extractAndSyncAnimatedAudio(
                            context = context,
                            mediaSourceUri = Uri.fromFile(mediaResult.file),
                            webpFile = processed.file,
                            fallbackMaxDurationMs = pack.effectiveMaxDurationMs,
                            speedConfig = speedConfig
                        )
                    } else {
                        null
                    }
                    val baseFile = withContext(Dispatchers.IO) {
                        preserveMediaSourceFile(context, Uri.fromFile(mediaResult.file), processed.file, willBeAnimated)
                    }
                    try { mediaResult.file.delete() } catch (ignored: Exception) {}

                    val newItem = PackStickerItem(
                        sourceUri = if (baseFile != null && baseFile.exists()) Uri.fromFile(baseFile) else processed.uri,
                        processedSticker = processed,
                        isAnimated = willBeAnimated,
                        name = defaultName,
                        emojis = listOf(mediaResult.defaultEmoji),
                        accessibilityText = defaultAccessibility,
                        soundFile = extractedAudio?.file,
                        soundDurationMs = extractedAudio?.durationMs ?: 0L,
                        soundSizeBytes = extractedAudio?.sizeBytes ?: 0L
                    )

                    _uiState.update { currentState ->
                        val currentTarget = currentState.packs.firstOrNull { it.id == targetPackId }
                        if (currentTarget != null) {
                            val updatedReal = currentTarget.realStickers + newItem
                            val interimPack = currentTarget.copy(
                                stickers = updatedReal,
                                imageDataVersion = currentTarget.nextImageDataVersion(),
                                updatedAt = System.currentTimeMillis()
                            )
                            val balancedPack = balancePlaceholders(context, interimPack)
                            val updatedPacks = currentState.packs.map { p ->
                                if (p.id == balancedPack.id) balancedPack else p
                            }
                            currentState.copy(
                                isProcessing = false,
                                processingProgress = "",
                                packs = updatedPacks,
                                activePackId = balancedPack.id,
                                currentScreen = CurrentScreen.PACK_DETAIL,
                                lastDiagnosticLog = null
                            )
                        } else {
                            currentState.copy(
                                isProcessing = false,
                                processingProgress = "",
                                lastDiagnosticLog = null
                            )
                        }
                    }
                    persistCurrentState()
                    onSuccess()
                } else {
                    val diagLog = DiagnosticLogger.getLog()
                    val msg = tr("No se pudo procesar el video de ${mediaResult.platform.localizedName()}.", "Could not process the video from ${mediaResult.platform.localizedName()}.")
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            processingProgress = "",
                            errorMessage = msg,
                            lastDiagnosticLog = diagLog
                        )
                    }
                    onError(msg)
                }
            } catch (e: Exception) {
                val diagLog = DiagnosticLogger.getLog()
                val errorMsg = e.message ?: tr("Error al descargar e importar medio.", "Error downloading and importing media.")
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        processingProgress = "",
                        errorMessage = errorMsg,
                        lastDiagnosticLog = diagLog
                    )
                }
                onError(errorMsg)
            } finally {
                try { downloadedMediaFile?.delete() } catch (_: Exception) {}
            }
        }
    }

    fun selectStickerForPreview(sticker: PackStickerItem?) {
        _uiState.update { it.copy(previewingSticker = sticker) }
    }

    fun startEditingMetadata(sticker: PackStickerItem) {
        _uiState.update { it.copy(editingMetadataSticker = sticker) }
    }

    fun dismissEditingMetadata() {
        _uiState.update { it.copy(editingMetadataSticker = null) }
    }

    fun updateStickerMetadata(
        stickerId: String,
        name: String,
        emojis: List<String>,
        accessibilityText: String
    ) {
        _uiState.update { state ->
            val activePack = state.activePack
            val updatedStickers = activePack.stickers.map { item ->
                if (item.id == stickerId) {
                    item.copy(
                        name = name.trim(),
                        emojis = emojis.take(3),
                        accessibilityText = accessibilityText.trim().take(125)
                    )
                } else item
            }
            val updatedPack = activePack.copy(
                stickers = updatedStickers,
                imageDataVersion = activePack.nextImageDataVersion(),
                updatedAt = System.currentTimeMillis()
            )
            val updatedPacks = state.packs.map { p ->
                if (p.id == updatedPack.id) updatedPack else p
            }
            state.copy(
                packs = updatedPacks,
                editingMetadataSticker = null
            )
        }
        persistCurrentState()
    }

    /**
     * Ajusta dinámicamente los stickers marcadores de posición (placeholders transparentes de 512x512)
     * para garantizar que paquetes con 1 o 2 stickers reales alcancen el mínimo estricto de 3 requerido por WhatsApp.
     * Si el paquete tiene 0 stickers reales o >= 3 reales, los placeholders se eliminan.
     */
    fun balancePlaceholders(context: Context, pack: StickerPack): StickerPack {
        val realStickers = pack.stickers.filter { !it.isPlaceholder }
        if (realStickers.isEmpty()) {
            pack.stickers.filter { it.isPlaceholder }.forEach {
                try { it.processedSticker.file.delete() } catch (ignored: Exception) {}
            }
            return pack.copy(stickers = emptyList())
        }

        if (realStickers.size in 1..2) {
            val neededPlaceholders = 3 - realStickers.size
            
            // Separar placeholders existentes en compatibles (mismo tipo isAnimated que el pack) e incompatibles
            val (compatiblePlaceholders, incompatiblePlaceholders) = pack.stickers
                .filter { it.isPlaceholder }
                .partition { it.isAnimated == pack.isAnimated }

            incompatiblePlaceholders.forEach {
                try { it.processedSticker.file.delete() } catch (ignored: Exception) {}
            }

            val finalPlaceholders = mutableListOf<PackStickerItem>()

            // Conservar placeholders compatibles existentes hasta completar los necesarios
            compatiblePlaceholders.take(neededPlaceholders).forEach {
                finalPlaceholders.add(it)
            }

            // Eliminar placeholders sobrantes si los hubiese
            if (compatiblePlaceholders.size > neededPlaceholders) {
                compatiblePlaceholders.drop(neededPlaceholders).forEach {
                    try { it.processedSticker.file.delete() } catch (ignored: Exception) {}
                }
            }

            // Generar nuevos placeholders faltantes con el tipo correcto (animado o estatico)
            val missingCount = neededPlaceholders - finalPlaceholders.size
            for (i in 1..missingCount) {
                val placeholder = StickerProcessor.createTransparentPlaceholderSticker(
                    context = context,
                    isAnimated = pack.isAnimated,
                    index = finalPlaceholders.size + 1
                )
                if (placeholder != null) {
                    finalPlaceholders.add(placeholder)
                }
            }

            return pack.copy(stickers = realStickers + finalPlaceholders)
        }

        // 3 o más stickers reales: eliminar todos los placeholders temporales
        pack.stickers.filter { it.isPlaceholder }.forEach {
            try { it.processedSticker.file.delete() } catch (ignored: Exception) {}
        }
        return pack.copy(stickers = realStickers)
    }

    /**
     * Asegura que el paquete activo tenga sus placeholders balanceados y con el tipo de animacion correcto.
     */
    fun ensurePlaceholdersBalancedForActivePack(context: Context) {
        _uiState.update { state ->
            val balanced = balancePlaceholders(context, state.activePack)
            if (balanced.stickers != state.activePack.stickers) {
                val updatedPacks = state.packs.map { p ->
                    if (p.id == balanced.id) balanced else p
                }
                state.copy(packs = updatedPacks)
            } else {
                state
            }
        }
    }

    /**
     * Establece el icono de bandeja predeterminado con el logo de la app (96x96 px PNG <50 KB con canal alfa) para el paquete activo.
     */
    fun setDefaultLogoTrayIconForActivePack(context: Context): Boolean {
        val activePack = _uiState.value.activePack
        val trayFile = StickerProcessor.createDefaultTrayIcon(
            context = context,
            packIdentifier = activePack.identifier
        )
        return if (trayFile != null) {
            _uiState.update { state ->
                val updatedPack = state.activePack.copy(
                    trayImageFile = trayFile,
                    imageDataVersion = state.activePack.nextImageDataVersion(),
                    updatedAt = System.currentTimeMillis()
                )
                val updatedPacks = state.packs.map { p ->
                    if (p.id == updatedPack.id) updatedPack else p
                }
                state.copy(packs = updatedPacks)
            }
            persistCurrentState()
            true
        } else {
            false
        }
    }

    /**
     * Genera el icono de bandeja para el paquete activo.
     * Si preferAppLogoDefault es verdadero y no se indico un sticker especifico, utiliza el logo de la app.
     */
    fun generateTrayIconForActivePack(
        context: Context,
        sourceSticker: PackStickerItem? = null,
        preferAppLogoDefault: Boolean = true
    ): Boolean {
        val activePack = _uiState.value.activePack
        if (preferAppLogoDefault && sourceSticker == null) {
            val defaultSuccess = setDefaultLogoTrayIconForActivePack(context)
            if (defaultSuccess) return true
        }

        val chosenSticker = sourceSticker ?: activePack.realStickers.firstOrNull() ?: activePack.stickers.firstOrNull() ?: return false
        val trayFile = StickerProcessor.generateTrayIcon(
            context = context,
            sourceFile = chosenSticker.processedSticker.file,
            packIdentifier = activePack.identifier
        )
        return if (trayFile != null) {
            _uiState.update { state ->
                val updatedPack = state.activePack.copy(
                    trayImageFile = trayFile,
                    imageDataVersion = state.activePack.nextImageDataVersion(),
                    updatedAt = System.currentTimeMillis()
                )
                val updatedPacks = state.packs.map { p ->
                    if (p.id == updatedPack.id) updatedPack else p
                }
                state.copy(packs = updatedPacks)
            }
            persistCurrentState()
            true
        } else {
            false
        }
    }

    /**
     * Establece el Tray Icon a partir de cualquier imagen de la galería elegida por el usuario.
     */
    fun setCustomTrayIconFromUri(context: Context, uri: Uri): Boolean {
        val activePack = _uiState.value.activePack
        val trayFile = StickerProcessor.processCustomTrayIcon(
            context = context,
            sourceUri = uri,
            packIdentifier = activePack.identifier
        )
        return if (trayFile != null) {
            _uiState.update { state ->
                val updatedPack = state.activePack.copy(
                    trayImageFile = trayFile,
                    imageDataVersion = state.activePack.nextImageDataVersion(),
                    updatedAt = System.currentTimeMillis()
                )
                val updatedPacks = state.packs.map { p ->
                    if (p.id == updatedPack.id) updatedPack else p
                }
                state.copy(packs = updatedPacks)
            }
            persistCurrentState()
            true
        } else {
            false
        }
    }

    /**
     * Establece un sticker específico del paquete como Tray Icon.
     */
    fun setTrayIconFromSticker(context: Context, sticker: PackStickerItem): Boolean {
        return generateTrayIconForActivePack(context, sourceSticker = sticker, preferAppLogoDefault = false)
    }

    fun autoAssignDefaultEmojisToUnlabeledStickers() {
        _uiState.update { state ->
            val activePack = state.activePack
            val defaultEmoji = "\u2B1C" // ⬜ (cuadrado blanco)
            val updatedStickers = activePack.stickers.mapIndexed { index, item ->
                if (item.emojis.isEmpty()) {
                    item.copy(
                        name = item.name.ifBlank { "Sticker ${index + 1}" },
                        emojis = listOf(defaultEmoji),
                        accessibilityText = item.accessibilityText.ifBlank { item.name.ifBlank { "Sticker ${index + 1}" } }
                    )
                } else item
            }
            val updatedPack = activePack.copy(
                stickers = updatedStickers,
                imageDataVersion = activePack.nextImageDataVersion(),
                updatedAt = System.currentTimeMillis()
            )
            val updatedPacks = state.packs.map { p ->
                if (p.id == updatedPack.id) updatedPack else p
            }
            state.copy(packs = updatedPacks)
        }
        persistCurrentState()
    }

    fun preparePackContentsJson(context: Context): Boolean {
        val activePack = _uiState.value.activePack
        if (activePack.trayImageFile == null && activePack.stickers.isNotEmpty()) {
            generateTrayIconForActivePack(context)
        }

        val packWithTray = _uiState.value.activePack
        val jsonString = ContentsJsonGenerator.generateContentsJson(packWithTray)

        val packDirectory = StickerPackStorage.savePackForExport(context, packWithTray)
        val savedFile = File(packDirectory, "contents.json")

        _uiState.update { state ->
            state.copy(
                generatedContentsJson = jsonString,
                savedContentsJsonFile = savedFile
            )
        }
        return true
    }

    /**
     * Valida y prepara un paquete para exportacion formal a WhatsApp.
     * Si no se especifica packId, utiliza el activePack.
     * Si le falta icono de bandeja o emojis, los genera/asigna automaticamente para permitir exportacion directa desde el menu.
     */
    fun prepareAndGetExportIntent(
        context: Context,
        targetPackage: String? = null,
        packId: String? = null
    ): Pair<Intent?, List<String>> {
        val targetPackId = packId ?: _uiState.value.activePackId
        var pack = _uiState.value.packs.firstOrNull { it.id == targetPackId } ?: _uiState.value.activePack

        // Asegurar que paquetes con 1 o 2 stickers tengan sus placeholders transparentes listos para exportar
        pack = balancePlaceholders(context, pack)

        // Si le faltan emojis, asignamos el cuadrado blanco automaticamente para no bloquear exportacion
        if (!pack.allStickersHaveEmojis && pack.stickers.isNotEmpty()) {
            val defaultEmoji = "\u2B1C"
            val filledStickers = pack.stickers.mapIndexed { idx, item ->
                if (item.emojis.isEmpty()) {
                    item.copy(
                        name = item.name.ifBlank { "Sticker ${idx + 1}" },
                        emojis = listOf(defaultEmoji),
                        accessibilityText = item.accessibilityText.ifBlank { item.name.ifBlank { "Sticker ${idx + 1}" } }
                    )
                } else item
            }
            pack = pack.copy(stickers = filledStickers)
        }

        // Si no tiene tray icon, generar el icono predeterminado con el logo de la app
        val currentTray = pack.trayImageFile
        if (currentTray == null || !currentTray.exists()) {
            val defaultTray = StickerProcessor.createDefaultTrayIcon(context, pack.identifier)
            if (defaultTray != null) {
                pack = pack.copy(trayImageFile = defaultTray)
            }
        }

        // Si el paquete ya fue exportado previamente, incrementamos la version para que WhatsApp detecte la actualizacion
        if (pack.isExportedToWhatsApp) {
            pack = pack.copy(imageDataVersion = pack.nextImageDataVersion())
        }

        // Actualizar el estado con el paquete listo
        val finalPack = pack
        _uiState.update { state ->
            val updatedPacks = state.packs.map { p ->
                if (p.id == finalPack.id) finalPack else p
            }
            state.copy(packs = updatedPacks)
        }
        persistCurrentState()

        val issues = finalPack.getValidationIssues()
        if (issues.isNotEmpty()) {
            return Pair(null, issues)
        }

        // Sincronizar paquete y archivos con almacenamiento interno de la app
        StickerPackStorage.savePackForExport(context, finalPack)

        val intent = WhatsAppExporter.createExportIntent(
            context = context,
            pack = finalPack,
            targetPackage = targetPackage
        )
        return Pair(intent, emptyList())
    }

    fun handleExportResult(result: ExportResult, exportedPackId: String? = null) {
        when (result) {
            is ExportResult.Success -> {
                val packIdToMark = exportedPackId ?: _uiState.value.activePackId
                val wasPreviouslyExported = _uiState.value.packs.firstOrNull { it.id == packIdToMark }?.isExportedToWhatsApp == true
                val successMessage = if (wasPreviouslyExported) {
                    tr("Paquete actualizado en WhatsApp con exito.", "Pack updated in WhatsApp successfully.")
                } else {
                    tr("Paquete anadido a WhatsApp con exito.", "Pack added to WhatsApp successfully.")
                }
                _uiState.update { state ->
                    val updatedPacks = state.packs.map { p ->
                        if (p.id == packIdToMark) p.copy(isExportedToWhatsApp = true) else p
                    }
                    state.copy(
                        packs = updatedPacks,
                        exportSuccessMessage = successMessage,
                        exportErrorMessage = null
                    )
                }
                persistCurrentState()
            }
            is ExportResult.Cancelled -> {
                if (!result.validationError.isNullOrBlank()) {
                    _uiState.update {
                        it.copy(
                            exportErrorMessage = tr("Error de validacion de WhatsApp: ${result.validationError}", "WhatsApp validation error: ${result.validationError}"),
                            exportSuccessMessage = null
                        )
                    }
                }
            }
            is ExportResult.Error -> {
                _uiState.update {
                    it.copy(
                        exportErrorMessage = result.message,
                        exportSuccessMessage = null
                    )
                }
            }
        }
    }

    fun dismissExportMessages() {
        _uiState.update { it.copy(exportSuccessMessage = null, exportErrorMessage = null) }
    }

    fun exportBackup(
        context: Context,
        selectedPackIds: Set<String>,
        outputUri: Uri
    ) {
        val currentPacks = _uiState.value.packs
        val packsToExport = if (selectedPackIds.isEmpty()) {
            currentPacks
        } else {
            currentPacks.filter { selectedPackIds.contains(it.id) }
        }

        if (packsToExport.isEmpty()) {
            _uiState.update { it.copy(backupErrorMessage = tr("No hay paquetes seleccionados para exportar.", "No packs selected to export.")) }
            return
        }

        _uiState.update { it.copy(isProcessing = true, backupErrorMessage = null, backupSuccessMessage = null) }

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(outputUri)?.use { out ->
                        StickerPackBackupManager.exportPacksToZip(packsToExport, out)
                    } ?: BackupExportResult.Error(tr("No se pudo abrir el archivo de destino para escritura.", "Could not open target file for writing."))
                } catch (e: Exception) {
                    BackupExportResult.Error(tr("Error al escribir el archivo de respaldo: ${e.message}", "Error writing backup file: ${e.message}"))
                }
            }

            _uiState.update { state ->
                when (result) {
                    is BackupExportResult.Success -> {
                        state.copy(
                            isProcessing = false,
                            backupSuccessMessage = tr("Respaldo exportado exitosamente: ${result.packsCount} paquete(s) y ${result.stickersCount} sticker(s).", "Backup exported successfully: ${result.packsCount} pack(s) and ${result.stickersCount} sticker(s)."),
                            backupErrorMessage = null
                        )
                    }
                    is BackupExportResult.Error -> {
                        state.copy(
                            isProcessing = false,
                            backupErrorMessage = result.message,
                            backupSuccessMessage = null
                        )
                    }
                }
            }
        }
    }

    fun importBackup(
        context: Context,
        inputUri: Uri
    ) {
        _uiState.update { it.copy(isProcessing = true, backupErrorMessage = null, backupSuccessMessage = null) }

        viewModelScope.launch {
            val existingIds = _uiState.value.packs.map { it.identifier }.toSet()
            val result = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(inputUri)?.use { inStream ->
                        StickerPackBackupManager.importPacksFromZip(context, inStream, existingIds)
                    } ?: BackupImportResult.Error(tr("No se pudo abrir el archivo seleccionado.", "Could not open selected file."))
                } catch (e: Exception) {
                    BackupImportResult.Error(tr("Error al leer el archivo de respaldo: ${e.message}", "Error reading backup file: ${e.message}"))
                }
            }

            _uiState.update { state ->
                when (result) {
                    is BackupImportResult.Success -> {
                        val updatedPacks = state.packs + result.importedPacks
                        val newActiveId = result.importedPacks.firstOrNull()?.id ?: state.activePackId
                        state.copy(
                            isProcessing = false,
                            packs = updatedPacks,
                            activePackId = newActiveId,
                            backupSuccessMessage = tr("Respaldo importado exitosamente: ${result.packsCount} paquete(s) y ${result.stickersCount} sticker(s).", "Backup imported successfully: ${result.packsCount} pack(s) and ${result.stickersCount} sticker(s)."),
                            backupErrorMessage = null
                        )
                    }
                    is BackupImportResult.Error -> {
                        state.copy(
                            isProcessing = false,
                            backupErrorMessage = result.message,
                            backupSuccessMessage = null
                        )
                    }
                }
            }
            persistCurrentState()
        }
    }

    fun dismissBackupMessages() {
        _uiState.update { it.copy(backupSuccessMessage = null, backupErrorMessage = null) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun dismissWarning() {
        _uiState.update { it.copy(warningMessage = null) }
    }

    fun checkForAppUpdateIfNeeded(context: Context) {
        val state = _uiState.value
        if (state.isUpdateChecking || state.isDownloadingUpdate) return
        val now = System.currentTimeMillis()
        if (lastAutoUpdateCheckMs == 0L || (now - lastAutoUpdateCheckMs) >= autoUpdateCheckIntervalMs) {
            checkForAppUpdate(context, isManualCheck = false)
        }
    }

    fun checkForAppUpdate(context: Context, isManualCheck: Boolean = false, retryOnFailure: Boolean = !isManualCheck) {
        if (_uiState.value.isUpdateChecking || _uiState.value.isDownloadingUpdate) return

        _uiState.update { it.copy(isUpdateChecking = true, updateErrorMessage = null) }

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                AppUpdateManager.checkLatestRelease(BuildConfig.VERSION_NAME)
            }

            result.onSuccess { updateInfo ->
                lastAutoUpdateCheckMs = System.currentTimeMillis()
                if (updateInfo != null) {
                    val prefs = AppUpdatePreferences(context.applicationContext)
                    val ignoredTag = prefs.getIgnoredVersion()
                    val isIgnored = (ignoredTag == updateInfo.versionTag)

                    _uiState.update { state ->
                        state.copy(
                            isUpdateChecking = false,
                            availableUpdate = updateInfo,
                            isUpdateIgnored = isIgnored,
                            isUpdateDialogVisible = isManualCheck || !isIgnored,
                            updateStatusMessage = if (isManualCheck) null else state.updateStatusMessage
                        )
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            isUpdateChecking = false,
                            availableUpdate = null,
                            updateStatusMessage = if (isManualCheck) {
                                tr("Ya tienes la version mas reciente (v${BuildConfig.VERSION_NAME})", "You already have the latest version (v${BuildConfig.VERSION_NAME})")
                            } else null
                        )
                    }
                }
            }.onFailure { error ->
                if (!isManualCheck && retryOnFailure) {
                    _uiState.update { it.copy(isUpdateChecking = false) }
                    kotlinx.coroutines.delay(2500L)
                    checkForAppUpdate(context, isManualCheck = false, retryOnFailure = false)
                    return@launch
                }
                _uiState.update { state ->
                    state.copy(
                        isUpdateChecking = false,
                        updateErrorMessage = if (isManualCheck) {
                            tr("No se pudo comprobar actualizaciones: ${error.message}", "Could not check for updates: ${error.message}")
                        } else null
                    )
                }
            }
        }
    }

    fun showUpdateDialog() {
        if (_uiState.value.availableUpdate != null) {
            _uiState.update { it.copy(isUpdateDialogVisible = true) }
        }
    }

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(isUpdateDialogVisible = false) }
    }

    fun ignoreCurrentUpdate(context: Context) {
        val currentUpdate = _uiState.value.availableUpdate ?: return
        AppUpdatePreferences(context.applicationContext).setIgnoredVersion(currentUpdate.versionTag)
        _uiState.update { it.copy(isUpdateIgnored = true, isUpdateDialogVisible = false) }
    }

    fun startUpdateDownload(context: Context) {
        val update = _uiState.value.availableUpdate ?: return
        if (_uiState.value.isDownloadingUpdate) return

        _uiState.update {
            it.copy(
                isDownloadingUpdate = true,
                updateDownloadProgress = 0f,
                updateErrorMessage = null,
                readyToInstallApk = null
            )
        }

        viewModelScope.launch {
            val destinationFile = File(context.cacheDir, "updates/update.apk")
            val downloadResult = withContext(Dispatchers.IO) {
                AppUpdateManager.downloadApk(
                    downloadUrl = update.downloadUrl,
                    destinationFile = destinationFile
                ) { progress, _, _ ->
                    _uiState.update { it.copy(updateDownloadProgress = progress) }
                }
            }

            downloadResult.onSuccess { apkFile ->
                _uiState.update {
                    it.copy(
                        isDownloadingUpdate = false,
                        updateDownloadProgress = 1f,
                        readyToInstallApk = apkFile
                    )
                }
                installApk(context, apkFile)
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isDownloadingUpdate = false,
                        updateErrorMessage = tr("Error al descargar actualizacion: ${error.message}", "Error downloading update: ${error.message}")
                    )
                }
            }
        }
    }

    fun installApk(context: Context, file: File? = null) {
        val apkFile = file ?: _uiState.value.readyToInstallApk ?: return
        try {
            val intent = AppUpdateManager.createInstallIntent(context, apkFile)
            context.startActivity(intent)
        } catch (e: Exception) {
            _uiState.update {
                it.copy(updateErrorMessage = tr("Error al iniciar instalador: ${e.message}", "Error launching installer: ${e.message}"))
            }
        }
    }

    /**
     * Re-descarga bajo demanda el medio desde su URL guardada en el nombre del sticker
     * usando la ventana extendida (~30s) para edicion de velocidad > 1.0x.
     */
    suspend fun redownloadUrlSourceForEditing(context: Context, sticker: PackStickerItem): Uri? {
        val url = sticker.extractSourceUrl() ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val mediaResult = UniversalMediaResolver.resolveAndDownload(
                    context = context,
                    inputUrl = url,
                    speedConfig = VideoSpeedConfig(mode = com.stickerforge.app.model.VideoDurationMode.CUSTOM_SPEED, speedMultiplier = 3.0f),
                    extendedDuration = true
                )
                val preserved = preserveMediaSourceFile(
                    context = context,
                    sourceUri = Uri.fromFile(mediaResult.file),
                    fallbackProcessedFile = sticker.processedSticker.file,
                    isAnimated = sticker.isAnimated
                )
                try { mediaResult.file.delete() } catch (ignored: Exception) {}
                val newUri = if (preserved != null && preserved.exists()) Uri.fromFile(preserved) else return@withContext null

                _uiState.update { state ->
                    val updatedEditing = if (state.editingSticker?.id == sticker.id) {
                        state.editingSticker.copy(sourceUri = newUri)
                    } else state.editingSticker
                    val updatedPacks = state.packs.map { pack ->
                        if (pack.id == state.activePackId) {
                            pack.copy(
                                stickers = pack.stickers.map { item ->
                                    if (item.id == sticker.id) item.copy(sourceUri = newUri) else item
                                }
                            )
                        } else pack
                    }
                    state.copy(editingSticker = updatedEditing, packs = updatedPacks)
                }
                persistCurrentState()
                newUri
            } catch (e: Exception) {
                DiagnosticLogger.logError("ViewModel", "Error re-descargando URL extendida: ${e.message}", e)
                null
            }
        }
    }

    fun dismissUpdateStatusMessage() {
        _uiState.update { it.copy(updateStatusMessage = null, updateErrorMessage = null) }
    }

    private fun resolveEditableSourceUri(
        context: Context,
        currentSticker: PackStickerItem,
        stickersDir: File
    ): Uri {
        val sourceFile = try {
            if (currentSticker.sourceUri.scheme == "file" && currentSticker.sourceUri.path != null) {
                File(currentSticker.sourceUri.path!!)
            } else null
        } catch (e: Exception) { null }

        if (sourceFile != null && sourceFile.exists()) {
            return currentSticker.sourceUri
        }

        val canOpen = try {
            context.contentResolver.openInputStream(currentSticker.sourceUri)?.use { true } ?: false
        } catch (e: Exception) { false }

        if (canOpen) {
            return currentSticker.sourceUri
        }

        val baseFile = File(stickersDir, "base_${currentSticker.processedSticker.file.name}")
        if (!baseFile.exists() && currentSticker.processedSticker.file.exists()) {
            try {
                currentSticker.processedSticker.file.copyTo(baseFile, overwrite = true)
            } catch (ignored: Exception) {}
        }
        return when {
            baseFile.exists() -> Uri.fromFile(baseFile)
            currentSticker.processedSticker.file.exists() -> Uri.fromFile(currentSticker.processedSticker.file)
            else -> currentSticker.sourceUri
        }
    }

    /**
     * Preserva el archivo fuente original (video/GIF o imagen estatica) para que la edicion
     * posterior en CropScreen conserve la duracion/resolucion disponible incluso tras cerrar la app.
     */
    private fun preserveMediaSourceFile(
        context: Context,
        sourceUri: Uri,
        fallbackProcessedFile: File,
        isAnimated: Boolean
    ): File? {
        val stickersDir = File(context.filesDir, "stickers").apply {
            if (!exists()) mkdirs()
        }
        val baseName = fallbackProcessedFile.nameWithoutExtension
        val mime = try { context.contentResolver.getType(sourceUri) } catch (e: Exception) { null }
        val rawUri = sourceUri.toString().lowercase()
        val ext = if (isAnimated) {
            when {
                mime?.contains("gif", ignoreCase = true) == true || rawUri.endsWith(".gif") -> "gif"
                mime?.contains("webp", ignoreCase = true) == true || rawUri.endsWith(".webp") -> "webp"
                else -> "mp4"
            }
        } else {
            when {
                mime?.contains("png", ignoreCase = true) == true || rawUri.endsWith(".png") -> "png"
                mime?.contains("webp", ignoreCase = true) == true || rawUri.endsWith(".webp") -> "webp"
                else -> "jpg"
            }
        }
        val destFile = File(stickersDir, "source_${baseName}.$ext")
        try {
            val maxCopyBytes = 50L * 1024L * 1024L
            var copied = 0L
            val inputStream = if (sourceUri.scheme == "file" && sourceUri.path != null) {
                File(sourceUri.path!!).inputStream()
            } else {
                context.contentResolver.openInputStream(sourceUri)
            }
            if (inputStream != null) {
                inputStream.use { input ->
                    destFile.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            if (copied + read > maxCopyBytes) {
                                break
                            }
                            output.write(buffer, 0, read)
                            copied += read
                        }
                    }
                }
                if (destFile.exists() && destFile.length() > 0L) {
                    return destFile
                }
            }
        } catch (ignored: Exception) {
            try { destFile.delete() } catch (_: Exception) {}
        }

        val fallbackBase = File(stickersDir, "base_${fallbackProcessedFile.name}")
        return try {
            fallbackProcessedFile.copyTo(fallbackBase, overwrite = true)
            fallbackBase
        } catch (ignored: Exception) {
            null
        }
    }

    fun attachAudioToSticker(context: Context, stickerId: String, audioUri: Uri) {
        if (_uiState.value.isProcessing) {
            _uiState.update {
                it.copy(warningMessage = tr("Ya hay un procesamiento en curso. Espera a que termine.", "Processing is already in progress. Please wait."))
            }
            return
        }
        val activePack = _uiState.value.activePack
        val targetSticker = activePack.stickers.firstOrNull { it.id == stickerId } ?: return
        if (targetSticker.isPlaceholder) return

        _uiState.update {
            it.copy(
                isProcessing = true,
                processingProgress = tr("Procesando audio del sticker...", "Processing sticker audio..."),
                errorMessage = null
            )
        }

        viewModelScope.launch {
            try {
                val targetMaxAudioMs = if (targetSticker.isAnimated) {
                    com.stickerforge.app.domain.AnimatedWebpEncoder
                        .readAnimatedWebpDurationMs(targetSticker.processedSticker.file)
                        .takeIf { it in 500L..StickerAudioProcessor.MAX_WHATSAPP_AUDIO_DURATION_MS }
                        ?: StickerAudioProcessor.MAX_WHATSAPP_AUDIO_DURATION_MS
                } else {
                    StickerAudioProcessor.MAX_WHATSAPP_AUDIO_DURATION_MS
                }
                val result = StickerAudioProcessor.processAudioFromUri(
                    context = context,
                    sourceUri = audioUri,
                    maxDurationMs = targetMaxAudioMs,
                    padToTargetDuration = targetSticker.isAnimated
                )
                result.fold(
                    onSuccess = { processedAudio ->
                        if (targetSticker.isAnimated) {
                            withContext(Dispatchers.IO) {
                                com.stickerforge.app.domain.AnimatedWebpEncoder.syncAnimatedWebpDurationMs(
                                    webpFile = targetSticker.processedSticker.file,
                                    targetDurationMs = processedAudio.durationMs,
                                    leadingPrimingMs = processedAudio.primingDelayMs
                                )
                            }
                        }
                        val previousSound = targetSticker.soundFile
                        _uiState.update { state ->
                            val currentActive = state.activePack
                            val updatedStickers = currentActive.stickers.map { item ->
                                if (item.id == stickerId) {
                                    item.copy(
                                        soundFile = processedAudio.file,
                                        soundDurationMs = processedAudio.durationMs,
                                        soundSizeBytes = processedAudio.sizeBytes
                                    )
                                } else {
                                    item
                                }
                            }
                            val updatedPack = currentActive.copy(
                                stickers = updatedStickers,
                                imageDataVersion = currentActive.nextImageDataVersion(),
                                updatedAt = System.currentTimeMillis()
                            )
                            val updatedPacks = state.packs.map { p ->
                                if (p.id == updatedPack.id) updatedPack else p
                            }
                            val secLabel = String.format(java.util.Locale.US, "%.1fs", processedAudio.durationMs / 1000.0)
                            val updatedEditing = if (state.editingSticker?.id == stickerId) {
                                updatedStickers.firstOrNull { it.id == stickerId }
                            } else {
                                state.editingSticker
                            }
                            state.copy(
                                isProcessing = false,
                                processingProgress = "",
                                packs = updatedPacks,
                                editingSticker = updatedEditing,
                                statusMessage = tr("Audio adjuntado ($secLabel).", "Audio attached ($secLabel).")
                            )
                        }
                        if (previousSound != null && previousSound.absolutePath != processedAudio.file.absolutePath) {
                            StickerAudioProcessor.deleteAudioFile(previousSound)
                        }
                        persistCurrentState()
                    },
                    onFailure = { error ->
                        val msg = if (error is NoAudioTrackException) {
                            tr("El archivo seleccionado no contiene una pista de audio.", "The selected file does not contain an audio track.")
                        } else {
                            tr("No se pudo procesar el audio: ${error.message ?: "formato no compatible"}", "Could not process audio: ${error.message ?: "unsupported format"}")
                        }
                        _uiState.update {
                            it.copy(
                                isProcessing = false,
                                processingProgress = "",
                                errorMessage = msg
                            )
                        }
                    }
                )
            } finally {
                _uiState.update { it.copy(isProcessing = false, processingProgress = "") }
            }
        }
    }

    fun removeAudioFromSticker(stickerId: String) {
        val activePack = _uiState.value.activePack
        val targetSticker = activePack.stickers.firstOrNull { it.id == stickerId } ?: return
        val previousSound = targetSticker.soundFile ?: return

        _uiState.update { state ->
            val currentActive = state.activePack
            val updatedStickers = currentActive.stickers.map { item ->
                if (item.id == stickerId) {
                    item.copy(
                        soundFile = null,
                        soundDurationMs = 0L,
                        soundSizeBytes = 0L
                    )
                } else {
                    item
                }
            }
            val updatedPack = currentActive.copy(
                stickers = updatedStickers,
                imageDataVersion = currentActive.nextImageDataVersion(),
                updatedAt = System.currentTimeMillis()
            )
            val updatedPacks = state.packs.map { p ->
                if (p.id == updatedPack.id) updatedPack else p
            }
            val updatedEditing = if (state.editingSticker?.id == stickerId) {
                updatedStickers.firstOrNull { it.id == stickerId }
            } else {
                state.editingSticker
            }
            state.copy(
                packs = updatedPacks,
                editingSticker = updatedEditing,
                statusMessage = tr("Audio eliminado del sticker.", "Audio removed from sticker.")
            )
        }
        StickerAudioProcessor.deleteAudioFile(previousSound)
        persistCurrentState()
    }

    fun attachOriginalAudioFromSourceUrl(context: Context, stickerId: String) {
        if (_uiState.value.isProcessing) {
            _uiState.update {
                it.copy(warningMessage = tr("Ya hay un procesamiento en curso. Espera a que termine.", "Processing is already in progress. Please wait."))
            }
            return
        }
        val activePack = _uiState.value.activePack
        val targetSticker = activePack.stickers.firstOrNull { it.id == stickerId } ?: return
        if (targetSticker.isPlaceholder) return
        val sourceUrl = targetSticker.extractSourceUrl()
        if (sourceUrl.isNullOrBlank()) {
            _uiState.update {
                it.copy(errorMessage = tr("Este sticker no tiene un enlace de origen guardado.", "This sticker does not have a saved source link."))
            }
            return
        }

        _uiState.update {
            it.copy(
                isProcessing = true,
                processingProgress = tr("Descargando audio original del enlace...", "Downloading original audio from link..."),
                errorMessage = null
            )
        }

        viewModelScope.launch {
            var downloadedFile: File? = null
            try {
                val targetMaxAudioMs = if (targetSticker.isAnimated) {
                    com.stickerforge.app.domain.AnimatedWebpEncoder
                        .readAnimatedWebpDurationMs(targetSticker.processedSticker.file)
                        .takeIf { it in 500L..StickerAudioProcessor.MAX_WHATSAPP_AUDIO_DURATION_MS }
                        ?: StickerAudioProcessor.MAX_WHATSAPP_AUDIO_DURATION_MS
                } else {
                    StickerAudioProcessor.MAX_WHATSAPP_AUDIO_DURATION_MS
                }

                // 1. Intentar primero con el archivo de video local preservado (exactamente el mismo del que salio el WebP)
                val localPreservedFile = if (targetSticker.sourceUri.scheme == "file" && targetSticker.sourceUri.path != null) {
                    File(targetSticker.sourceUri.path!!).takeIf {
                        it.exists() && it.length() > 0L &&
                            !it.extension.equals("webp", ignoreCase = true) &&
                            !it.extension.equals("gif", ignoreCase = true)
                    }
                } else null

                val localResult = if (localPreservedFile != null) {
                    val localUri = Uri.fromFile(localPreservedFile)
                    val videoStartPtsUs = if (targetSticker.isAnimated) {
                        withContext(Dispatchers.IO) {
                            com.stickerforge.app.domain.AnimatedWebpEncoder.extractFirstVideoPtsUs(context, localUri)
                        }
                    } else 0L
                    StickerAudioProcessor.processAudioFromUri(
                        context = context,
                        sourceUri = localUri,
                        maxDurationMs = targetMaxAudioMs,
                        videoStartPtsUs = videoStartPtsUs,
                        padToTargetDuration = targetSticker.isAnimated
                    )
                } else null

                val result = if (localResult != null && localResult.isSuccess) {
                    localResult
                } else {
                    val mediaResult = withContext(Dispatchers.IO) {
                        UniversalMediaResolver.resolveAndDownload(context, sourceUrl, VideoSpeedConfig())
                    }
                    downloadedFile = mediaResult.file
                    val remoteUri = Uri.fromFile(mediaResult.file)
                    val videoStartPtsUs = if (targetSticker.isAnimated) {
                        withContext(Dispatchers.IO) {
                            com.stickerforge.app.domain.AnimatedWebpEncoder.extractFirstVideoPtsUs(context, remoteUri)
                        }
                    } else 0L
                    StickerAudioProcessor.processAudioFromUri(
                        context = context,
                        sourceUri = remoteUri,
                        maxDurationMs = targetMaxAudioMs,
                        videoStartPtsUs = videoStartPtsUs,
                        padToTargetDuration = targetSticker.isAnimated
                    )
                }

                result.fold(
                    onSuccess = { processedAudio ->
                        if (targetSticker.isAnimated) {
                            withContext(Dispatchers.IO) {
                                com.stickerforge.app.domain.AnimatedWebpEncoder.syncAnimatedWebpDurationMs(
                                    webpFile = targetSticker.processedSticker.file,
                                    targetDurationMs = processedAudio.durationMs,
                                    leadingPrimingMs = processedAudio.primingDelayMs
                                )
                            }
                        }
                        val previousSound = targetSticker.soundFile
                        _uiState.update { state ->
                            val currentActive = state.activePack
                            val updatedStickers = currentActive.stickers.map { item ->
                                if (item.id == stickerId) {
                                    item.copy(
                                        soundFile = processedAudio.file,
                                        soundDurationMs = processedAudio.durationMs,
                                        soundSizeBytes = processedAudio.sizeBytes
                                    )
                                } else {
                                    item
                                }
                            }
                            val updatedPack = currentActive.copy(
                                stickers = updatedStickers,
                                imageDataVersion = currentActive.nextImageDataVersion(),
                                updatedAt = System.currentTimeMillis()
                            )
                            val updatedPacks = state.packs.map { p ->
                                if (p.id == updatedPack.id) updatedPack else p
                            }
                            val updatedEditing = if (state.editingSticker?.id == stickerId) {
                                updatedStickers.firstOrNull { it.id == stickerId }
                            } else {
                                state.editingSticker
                            }
                            val secLabel = String.format(java.util.Locale.US, "%.1fs", processedAudio.durationMs / 1000.0)
                            state.copy(
                                isProcessing = false,
                                processingProgress = "",
                                packs = updatedPacks,
                                editingSticker = updatedEditing,
                                statusMessage = tr("Audio original adjuntado ($secLabel).", "Original audio attached ($secLabel).")
                            )
                        }
                        if (previousSound != null && previousSound.absolutePath != processedAudio.file.absolutePath) {
                            StickerAudioProcessor.deleteAudioFile(previousSound)
                        }
                        persistCurrentState()
                    },
                    onFailure = { error ->
                        val msg = if (error is NoAudioTrackException) {
                            tr("El video del enlace no contiene pista de audio.", "The linked video does not contain an audio track.")
                        } else {
                            tr("No se pudo extraer el audio original: ${error.message ?: "error"}", "Could not extract original audio: ${error.message ?: "error"}")
                        }
                        _uiState.update {
                            it.copy(isProcessing = false, processingProgress = "", errorMessage = msg)
                        }
                    }
                )
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        processingProgress = "",
                        errorMessage = tr("Error al descargar audio del enlace: ${e.message ?: "desconocido"}", "Error downloading audio from link: ${e.message ?: "unknown"}")
                    )
                }
            } finally {
                try { downloadedFile?.delete() } catch (_: Exception) {}
                _uiState.update { it.copy(isProcessing = false, processingProgress = "") }
            }
        }
    }

    /**
     * Descarga el audio de una URL (YouTube, TikTok, Instagram, X/Twitter, Facebook o enlace directo)
     * y lo adjunta al sticker seleccionado (estatico o animado), sincronizando el bucle si es animado.
     */
    fun attachAudioFromUrl(context: Context, stickerId: String, rawUrl: String) {
        if (_uiState.value.isProcessing) {
            _uiState.update {
                it.copy(warningMessage = tr("Ya hay un procesamiento en curso. Espera a que termine.", "Processing is already in progress. Please wait."))
            }
            return
        }
        val activePack = _uiState.value.activePack
        val targetSticker = activePack.stickers.firstOrNull { it.id == stickerId } ?: return
        if (targetSticker.isPlaceholder) return

        val extractedUrl = Regex("""https?://[^\s]+""").find(rawUrl.trim())?.value ?: rawUrl.trim()
        if (!extractedUrl.startsWith("http://", ignoreCase = true) && !extractedUrl.startsWith("https://", ignoreCase = true)) {
            _uiState.update {
                it.copy(errorMessage = tr("Ingresa un enlace valido que comience con http:// o https://.", "Enter a valid link starting with http:// or https://."))
            }
            return
        }

        val platform = UniversalMediaResolver.detectPlatform(extractedUrl)
        _uiState.update {
            it.copy(
                isProcessing = true,
                processingProgress = tr(
                    "Descargando audio desde ${platform.localizedName()}...",
                    "Downloading audio from ${platform.localizedName()}..."
                ),
                errorMessage = null
            )
        }

        viewModelScope.launch {
            var downloadedFile: File? = null
            try {
                val mediaResult = withContext(Dispatchers.IO) {
                    UniversalMediaResolver.resolveAndDownloadAudio(context, extractedUrl)
                }
                downloadedFile = mediaResult.file

                val targetMaxAudioMs = if (targetSticker.isAnimated) {
                    com.stickerforge.app.domain.AnimatedWebpEncoder
                        .readAnimatedWebpDurationMs(targetSticker.processedSticker.file)
                        .takeIf { it in 500L..StickerAudioProcessor.MAX_WHATSAPP_AUDIO_DURATION_MS }
                        ?: StickerAudioProcessor.MAX_WHATSAPP_AUDIO_DURATION_MS
                } else {
                    StickerAudioProcessor.MAX_WHATSAPP_AUDIO_DURATION_MS
                }

                val result = StickerAudioProcessor.processAudioFromUri(
                    context = context,
                    sourceUri = Uri.fromFile(mediaResult.file),
                    maxDurationMs = targetMaxAudioMs,
                    padToTargetDuration = targetSticker.isAnimated
                )

                result.fold(
                    onSuccess = { processedAudio ->
                        if (targetSticker.isAnimated) {
                            withContext(Dispatchers.IO) {
                                com.stickerforge.app.domain.AnimatedWebpEncoder.syncAnimatedWebpDurationMs(
                                    webpFile = targetSticker.processedSticker.file,
                                    targetDurationMs = processedAudio.durationMs,
                                    leadingPrimingMs = processedAudio.primingDelayMs
                                )
                            }
                        }
                        val previousSound = targetSticker.soundFile
                        _uiState.update { state ->
                            val currentActive = state.activePack
                            val updatedStickers = currentActive.stickers.map { item ->
                                if (item.id == stickerId) {
                                    item.copy(
                                        soundFile = processedAudio.file,
                                        soundDurationMs = processedAudio.durationMs,
                                        soundSizeBytes = processedAudio.sizeBytes
                                    )
                                } else {
                                    item
                                }
                            }
                            val updatedPack = currentActive.copy(
                                stickers = updatedStickers,
                                imageDataVersion = currentActive.nextImageDataVersion(),
                                updatedAt = System.currentTimeMillis()
                            )
                            val updatedPacks = state.packs.map { p ->
                                if (p.id == updatedPack.id) updatedPack else p
                            }
                            val updatedEditing = if (state.editingSticker?.id == stickerId) {
                                updatedStickers.firstOrNull { it.id == stickerId }
                            } else {
                                state.editingSticker
                            }
                            val secLabel = String.format(java.util.Locale.US, "%.1fs", processedAudio.durationMs / 1000.0)
                            state.copy(
                                isProcessing = false,
                                processingProgress = "",
                                packs = updatedPacks,
                                editingSticker = updatedEditing,
                                statusMessage = tr(
                                    "Audio importado desde ${mediaResult.platform.localizedName()} ($secLabel).",
                                    "Audio imported from ${mediaResult.platform.localizedName()} ($secLabel)."
                                )
                            )
                        }
                        if (previousSound != null && previousSound.absolutePath != processedAudio.file.absolutePath) {
                            StickerAudioProcessor.deleteAudioFile(previousSound)
                        }
                        persistCurrentState()
                    },
                    onFailure = { error ->
                        val msg = if (error is NoAudioTrackException) {
                            tr("El enlace no contiene pista de audio.", "The link does not contain an audio track.")
                        } else {
                            tr("No se pudo extraer el audio del enlace: ${error.message ?: "error"}", "Could not extract audio from link: ${error.message ?: "error"}")
                        }
                        _uiState.update {
                            it.copy(isProcessing = false, processingProgress = "", errorMessage = msg)
                        }
                    }
                )
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        processingProgress = "",
                        errorMessage = tr(
                            "Error al descargar audio del enlace: ${e.message ?: "desconocido"}",
                            "Error downloading audio from link: ${e.message ?: "unknown"}"
                        )
                    )
                }
            } finally {
                try { downloadedFile?.delete() } catch (_: Exception) {}
                _uiState.update { it.copy(isProcessing = false, processingProgress = "") }
            }
        }
    }

    /**
     * Extrae el audio sincronizado con el PTS inicial del video y su velocidad efectiva,
     * y bloquea la duracion exacta de los chunks ANMF del WebP animado a la duracion real
     * decodificada del archivo .m4a/.opus resultante (eliminando la deriva acumulada en bucle).
     */
    private suspend fun extractAndSyncAnimatedAudio(
        context: Context,
        mediaSourceUri: Uri,
        webpFile: File,
        fallbackMaxDurationMs: Long,
        speedConfig: VideoSpeedConfig = VideoSpeedConfig()
    ): com.stickerforge.app.domain.ProcessedStickerAudio? {
        val exactStickerDurationMs = com.stickerforge.app.domain.AnimatedWebpEncoder
            .readAnimatedWebpDurationMs(webpFile)
            .takeIf { it in 500L..StickerAudioProcessor.MAX_WHATSAPP_AUDIO_DURATION_MS }
            ?: fallbackMaxDurationMs

        val effectiveSpeed = withContext(Dispatchers.IO) {
            if (speedConfig.mode == com.stickerforge.app.model.VideoDurationMode.TRUNCATE_AT_MAX &&
                kotlin.math.abs(speedConfig.speedMultiplier - 1.0f) < 0.01f
            ) {
                1.0f
            } else {
                val sourceDurMs = readSourceVideoDurationMs(context, mediaSourceUri)
                    .takeIf { it > 0L } ?: exactStickerDurationMs
                speedConfig.calculateEffectiveMultiplier(sourceDurMs, fallbackMaxDurationMs)
            }
        }

        val videoStartPtsUs = withContext(Dispatchers.IO) {
            com.stickerforge.app.domain.AnimatedWebpEncoder.extractFirstVideoPtsUs(context, mediaSourceUri)
        }

        val processedAudio = StickerAudioProcessor.processAudioFromUri(
            context = context,
            sourceUri = mediaSourceUri,
            maxDurationMs = exactStickerDurationMs,
            videoStartPtsUs = videoStartPtsUs,
            speedMultiplier = effectiveSpeed,
            padToTargetDuration = true
        ).getOrNull() ?: return null

        withContext(Dispatchers.IO) {
            com.stickerforge.app.domain.AnimatedWebpEncoder.syncAnimatedWebpDurationMs(
                webpFile = webpFile,
                targetDurationMs = processedAudio.durationMs,
                leadingPrimingMs = processedAudio.primingDelayMs
            )
        }
        return processedAudio
    }

    private fun readSourceVideoDurationMs(context: Context, uri: Uri): Long {
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            if (uri.scheme == "file" && uri.path != null) {
                retriever.setDataSource(uri.path!!)
            } else {
                retriever.setDataSource(context, uri)
            }
            retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    private fun cleanupStaleCacheFiles(appContext: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Limpiar APK descargado de actualizaciones previas (~12 MB)
                val cachedUpdateApk = File(appContext.cacheDir, "updates/update.apk")
                if (cachedUpdateApk.exists()) {
                    cachedUpdateApk.delete()
                }
                // Limpiar archivos temporales de descargas/importaciones huerfanos (> 6 horas)
                val cutoffMs = System.currentTimeMillis() - (6L * 60L * 60L * 1000L)
                val tempPrefixes = listOf(
                    "youtube_", "twitter_temp_", "tiktok_media_",
                    "fb_media_", "instagram_", "direct_media_", "import_"
                )
                appContext.cacheDir.listFiles()?.forEach { file ->
                    val name = file.name
                    if (tempPrefixes.any { name.startsWith(it) } && file.lastModified() < cutoffMs) {
                        if (file.isDirectory) file.deleteRecursively() else file.delete()
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun deletePackFiles(pack: StickerPack) {
        pack.stickers.forEach { deleteStickerSourceFile(it) }
        try {
            val tray = pack.trayImageFile
            if (tray != null && tray.exists()) {
                val trayShared = _uiState.value.packs.any { other ->
                    other.id != pack.id && other.trayImageFile?.absolutePath == tray.absolutePath
                }
                if (!trayShared) tray.delete()
            }
        } catch (_: Exception) {}
        try {
            val filesDir = appFilesDir
            if (filesDir != null && pack.identifier.isNotBlank()) {
                val exportedPackDir = File(filesDir, "packs/${pack.identifier}")
                if (exportedPackDir.exists() && exportedPackDir.isDirectory) {
                    exportedPackDir.deleteRecursively()
                }
            }
        } catch (_: Exception) {}
    }

    private fun deleteStickerSourceFile(sticker: PackStickerItem) {
        try {
            if (sticker.sourceUri.scheme == "file" && sticker.sourceUri.path != null) {
                val f = File(sticker.sourceUri.path!!)
                if (f.exists() && (f.name.startsWith("source_") || f.name.startsWith("base_"))) {
                    f.delete()
                }
            }
        } catch (ignored: Exception) {}
        try {
            val processedFile = sticker.processedSticker.file
            if (processedFile.exists() && processedFile.name.startsWith("sticker_")) {
                val sharedElsewhere = _uiState.value.packs.any { p ->
                    p.stickers.any { other ->
                        other.id != sticker.id && other.processedSticker.file.absolutePath == processedFile.absolutePath
                    }
                }
                if (!sharedElsewhere) {
                    processedFile.delete()
                }
            }
        } catch (ignored: Exception) {}
        StickerAudioProcessor.deleteAudioFile(sticker.soundFile)
    }
}
