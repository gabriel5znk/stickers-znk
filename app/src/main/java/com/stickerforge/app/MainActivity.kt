package com.stickerforge.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.stickerforge.app.util.AppLocale
import com.stickerforge.app.util.tr
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stickerforge.app.ui.screens.CropScreen
import com.stickerforge.app.ui.screens.PackDetailScreen
import com.stickerforge.app.ui.screens.PackListScreen
import com.stickerforge.app.ui.screens.PackMetadataReviewScreen
import com.stickerforge.app.ui.screens.PackPreviewScreen
import com.stickerforge.app.ui.theme.StickerForgeTheme
import com.stickerforge.app.ui.viewmodel.CurrentScreen
import com.stickerforge.app.ui.viewmodel.StickerViewModel

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.stickerforge.app.data.AppPreferences
import com.stickerforge.app.ui.components.AppUpdateDialog
import com.stickerforge.app.ui.components.LegalDisclaimerDialog
import com.stickerforge.app.ui.components.ShareTargetPackDialog
import com.stickerforge.app.ui.components.SharedMediaPayload
import com.stickerforge.app.ui.components.VideoSpeedConfigDialog

class MainActivity : ComponentActivity() {

    private val stickerViewModel: StickerViewModel by viewModels()
    private val pendingSharePayload = mutableStateOf<SharedMediaPayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        stickerViewModel.initRepository(applicationContext)
        handleIncomingIntent(intent)

        setContent {
            StickerForgeTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val uiState by stickerViewModel.uiState.collectAsStateWithLifecycle()
                    val baseContext = LocalContext.current
                    val localizedCtx = remember(baseContext, uiState.appLanguage) {
                        AppLocale.localizedContext(baseContext, uiState.appLanguage)
                    }
                    CompositionLocalProvider(
                        LocalContext provides localizedCtx,
                        LocalConfiguration provides localizedCtx.resources.configuration,
                        LocalActivityResultRegistryOwner provides this@MainActivity,
                        LocalOnBackPressedDispatcherOwner provides this@MainActivity
                    ) {
                    val context = LocalContext.current
                    val appPreferences = remember(applicationContext) { AppPreferences(applicationContext) }
                    var showLegalDisclaimer by remember {
                        mutableStateOf(!appPreferences.isDisclaimerAccepted())
                    }
                    var activeSharePayload by remember { pendingSharePayload }
                    var pendingSpeedTarget by remember { mutableStateOf<Triple<SharedMediaPayload, String, Boolean>?>(null) }

                    val executeShareImport: (SharedMediaPayload, String, com.stickerforge.app.model.VideoSpeedConfig, Boolean) -> Unit = { payload, targetPackId, speedConfig, keepAudio ->
                        when (payload) {
                            is SharedMediaPayload.TextUrl -> {
                                stickerViewModel.addUrlMediaToPack(context, targetPackId, payload.url, speedConfig, keepAudio = keepAudio)
                            }
                            is SharedMediaPayload.SingleMedia -> {
                                stickerViewModel.addImagesToPack(context, targetPackId, listOf(payload.uri), speedConfig, keepAudio = keepAudio)
                            }
                            is SharedMediaPayload.MultipleImages -> {
                                stickerViewModel.addImagesToPack(context, targetPackId, payload.uris, speedConfig, keepAudio = keepAudio)
                            }
                        }
                    }

                    // Dialogo cuando se comparte contenido hacia la app desde otra aplicacion
                    activeSharePayload?.let { payload ->
                        ShareTargetPackDialog(
                            payload = payload,
                            packs = uiState.packs,
                            sortOption = uiState.packSortOption,
                            onSelectSortOption = { stickerViewModel.setPackSortOption(it) },
                            onDismiss = { activeSharePayload = null },
                            onSelectPack = { targetPackId, keepAudio ->
                                activeSharePayload = null
                                val targetPack = uiState.packs.firstOrNull { it.id == targetPackId }
                                val needsVideoConfig = targetPack?.isAnimated == true &&
                                    (payload is SharedMediaPayload.TextUrl || (payload is SharedMediaPayload.SingleMedia && payload.isVideo))
                                if (needsVideoConfig) {
                                    pendingSpeedTarget = Triple(payload, targetPackId, keepAudio)
                                } else {
                                    executeShareImport(payload, targetPackId, com.stickerforge.app.model.VideoSpeedConfig(), keepAudio)
                                }
                            },
                            onCreatePackAndImport = { name, isAnimated, keepAudio ->
                                activeSharePayload = null
                                stickerViewModel.createNewPack(name = name, isAnimated = isAnimated)
                                val newPack = stickerViewModel.uiState.value.activePack
                                val needsVideoConfig = newPack.isAnimated &&
                                    (payload is SharedMediaPayload.TextUrl || (payload is SharedMediaPayload.SingleMedia && payload.isVideo))
                                if (needsVideoConfig) {
                                    pendingSpeedTarget = Triple(payload, newPack.id, keepAudio)
                                } else {
                                    executeShareImport(payload, newPack.id, com.stickerforge.app.model.VideoSpeedConfig(), keepAudio)
                                }
                            }
                        )
                    }

                    pendingSpeedTarget?.let { (payload, targetPackId, keepAudio) ->
                        val targetPack = uiState.packs.firstOrNull { it.id == targetPackId }
                        VideoSpeedConfigDialog(
                            packName = targetPack?.name ?: tr("Paquete", "Pack"),
                            packMaxDurationMs = targetPack?.effectiveMaxDurationMs ?: 9600L,
                            onDismiss = { pendingSpeedTarget = null },
                            onConfirm = { speedConfig ->
                                pendingSpeedTarget = null
                                executeShareImport(payload, targetPackId, speedConfig, keepAudio)
                            }
                        )
                    }

                    BackHandler(enabled = uiState.currentScreen != CurrentScreen.PACKS_LIST) {
                        when (uiState.currentScreen) {
                            CurrentScreen.CROP -> stickerViewModel.cancelEditingSticker()
                            CurrentScreen.METADATA_REVIEW -> stickerViewModel.navigateTo(CurrentScreen.PACK_DETAIL)
                            CurrentScreen.PACK_DETAIL -> stickerViewModel.navigateBackToPacksList()
                            CurrentScreen.PREVIEW -> stickerViewModel.navigateTo(CurrentScreen.PACK_DETAIL)
                            CurrentScreen.PACKS_LIST -> { }
                        }
                    }

                    Crossfade(
                        targetState = uiState.currentScreen,
                        label = "screen_transition"
                    ) { screen ->
                        when (screen) {
                            CurrentScreen.PACKS_LIST -> {
                                PackListScreen(viewModel = stickerViewModel)
                            }
                            CurrentScreen.PACK_DETAIL -> {
                                PackDetailScreen(
                                    viewModel = stickerViewModel,
                                    onProceedToPhase3 = {
                                        stickerViewModel.navigateTo(CurrentScreen.METADATA_REVIEW)
                                    }
                                )
                            }
                            CurrentScreen.METADATA_REVIEW -> {
                                PackMetadataReviewScreen(viewModel = stickerViewModel)
                            }
                            CurrentScreen.CROP -> {
                                val stickerToEdit = uiState.editingSticker
                                if (stickerToEdit != null) {
                                    CropScreen(
                                        stickerItem = stickerToEdit,
                                        packMaxDurationMs = uiState.activePack.effectiveMaxDurationMs,
                                        isProcessing = uiState.isProcessing,
                                        onBack = {
                                            stickerViewModel.cancelEditingSticker()
                                        },
                                        onSaveCrop = { newCrop, speedConfig ->
                                            stickerViewModel.saveEditedCrop(context, newCrop, speedConfig)
                                        },
                                        onRedownloadExtendedSource = {
                                            stickerViewModel.redownloadUrlSourceForEditing(context, stickerToEdit)
                                        },
                                        onSaveMetadata = { name, emojis, accessibilityText ->
                                            stickerViewModel.updateStickerMetadata(stickerToEdit.id, name, emojis, accessibilityText)
                                        }
                                    )
                                } else {
                                    stickerViewModel.navigateTo(CurrentScreen.PACK_DETAIL)
                                }
                            }
                            CurrentScreen.PREVIEW -> {
                                PackPreviewScreen(
                                    viewModel = stickerViewModel,
                                    onBack = {
                                        stickerViewModel.navigateTo(CurrentScreen.PACK_DETAIL)
                                    },
                                    onProceedToExport = {
                                        stickerViewModel.navigateTo(CurrentScreen.METADATA_REVIEW)
                                    }
                                )
                            }
                        }
                    }

                    if (uiState.isUpdateDialogVisible && uiState.availableUpdate != null) {
                        AppUpdateDialog(
                            updateInfo = uiState.availableUpdate!!,
                            currentVersionName = BuildConfig.VERSION_NAME,
                            isDownloading = uiState.isDownloadingUpdate,
                            downloadProgress = uiState.updateDownloadProgress,
                            readyToInstall = uiState.readyToInstallApk != null,
                            errorMessage = uiState.updateErrorMessage,
                            onUpdate = { stickerViewModel.startUpdateDownload(context) },
                            onInstall = { stickerViewModel.installApk(context) },
                            onDismiss = { stickerViewModel.dismissUpdateDialog() },
                            onIgnoreThisVersion = { stickerViewModel.ignoreCurrentUpdate(context) }
                        )
                    }

                    if (showLegalDisclaimer) {
                        LegalDisclaimerDialog(
                            onAccept = {
                                appPreferences.setDisclaimerAccepted(true)
                                showLegalDisclaimer = false
                            },
                            onCloseApp = {
                                finishAffinity()
                            }
                        )
                    }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        stickerViewModel.checkForAppUpdateIfNeeded(applicationContext)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        val type = intent.type ?: ""

        when (action) {
            Intent.ACTION_SEND -> {
                if ("text/plain" == type) {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                    if (!sharedText.isNullOrBlank()) {
                        val extractedUrl = extractUrlFromText(sharedText)
                        pendingSharePayload.value = SharedMediaPayload.TextUrl(extractedUrl ?: sharedText.trim())
                    }
                } else if (type.startsWith("image/") || type.startsWith("video/")) {
                    val streamUri = if (android.os.Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                    }
                    if (streamUri != null) {
                        val isVideo = type.startsWith("video/")
                        pendingSharePayload.value = SharedMediaPayload.SingleMedia(streamUri, isVideo)
                    }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                if (type.startsWith("image/")) {
                    val streamUris = if (android.os.Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                    }
                    if (!streamUris.isNullOrEmpty()) {
                        pendingSharePayload.value = SharedMediaPayload.MultipleImages(streamUris.filterNotNull())
                    }
                }
            }
        }
    }

    private fun extractUrlFromText(text: String): String? {
        val pattern = Regex("""https?://[^\s]+""")
        val match = pattern.find(text)
        return match?.value
    }
}
