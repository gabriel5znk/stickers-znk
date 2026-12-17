package com.stickerforge.app.ui.components

import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stickerforge.app.domain.SocialPlatform
import com.stickerforge.app.domain.UniversalMediaResolver
import com.stickerforge.app.model.PackStickerItem
import com.stickerforge.app.ui.theme.*
import com.stickerforge.app.util.tr
import java.util.Locale

@Composable
fun StickerAudioDialog(
    stickerItem: PackStickerItem,
    onDismiss: () -> Unit,
    onAttachAudio: (Uri) -> Unit,
    onRemoveAudio: () -> Unit,
    onDownloadOriginalAudio: (() -> Unit)? = null,
    onAttachAudioFromUrl: ((String) -> Unit)? = null
) {
    var isPlaying by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var audioUrlInput by remember { mutableStateOf("") }
    val clipboardManager = LocalClipboardManager.current

    fun stopPlayback() {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        isPlaying = false
    }

    DisposableEffect(stickerItem.id, stickerItem.soundFile?.absolutePath) {
        onDispose {
            stopPlayback()
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            stopPlayback()
            onAttachAudio(uri)
        }
    }

    AlertDialog(
        onDismissRequest = {
            stopPlayback()
            onDismiss()
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (stickerItem.hasSound) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = null,
                    tint = if (stickerItem.hasSound) EmeraldLight else TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = tr("Audio del sticker", "Sticker audio"),
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    fontSize = 18.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (stickerItem.hasSound && stickerItem.soundFile != null) {
                    val durationSec = String.format(Locale.US, "%.1fs", stickerItem.soundDurationMs / 1000.0)
                    val sizeKb = String.format(Locale.US, "%.1f KB", stickerItem.soundSizeBytes / 1024.0)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CardDark,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("Audio adjunto", "Audio attached"),
                                    color = EmeraldLight,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "$durationSec · $sizeKb · ${stickerItem.soundFile.extension.uppercase(Locale.US)}",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            FilledTonalIconButton(
                                onClick = {
                                    if (isPlaying) {
                                        stopPlayback()
                                    } else {
                                        stopPlayback()
                                        try {
                                            val mp = MediaPlayer().apply {
                                                setDataSource(stickerItem.soundFile.absolutePath)
                                                setOnCompletionListener {
                                                    stopPlayback()
                                                }
                                                setOnErrorListener { _, _, _ ->
                                                    stopPlayback()
                                                    true
                                                }
                                                prepare()
                                                start()
                                            }
                                            mediaPlayer = mp
                                            isPlaying = true
                                        } catch (_: Exception) {
                                            stopPlayback()
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) tr("Detener", "Stop") else tr("Reproducir", "Play")
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = tr(
                            "Este sticker no tiene audio. Puedes adjuntar un archivo local (MP3, M4A, OGG o WAV) o extraer el audio desde un enlace de YouTube u otra red. Se ajustara automaticamente a un maximo de 9.6 segundos.",
                            "This sticker has no audio. You can attach a local file (MP3, M4A, OGG, or WAV) or extract audio from a YouTube or social media link. It will be automatically trimmed to a maximum of 9.6 seconds."
                        ),
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }

                Button(
                    onClick = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.AudioFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (stickerItem.hasSound) {
                            tr("Reemplazar con archivo local", "Replace with local file")
                        } else {
                            tr("Adjuntar archivo de audio", "Attach audio file")
                        }
                    )
                }

                if (onAttachAudioFromUrl != null) {
                    val trimmedUrl = audioUrlInput.trim()
                    val detectedPlatform = remember(trimmedUrl) {
                        if (trimmedUrl.isBlank()) SocialPlatform.UNKNOWN
                        else UniversalMediaResolver.detectPlatform(trimmedUrl)
                    }
                    val hasValidUrl = trimmedUrl.contains("http://", ignoreCase = true) ||
                        trimmedUrl.contains("https://", ignoreCase = true)

                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                    Text(
                        text = tr("Importar audio desde enlace (URL)", "Import audio from link (URL)"),
                        color = TextPrimary,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    )

                    OutlinedTextField(
                        value = audioUrlInput,
                        onValueChange = { audioUrlInput = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(
                                text = tr("Pega enlace de YouTube, TikTok, IG, X...", "Paste YouTube, TikTok, IG, X link..."),
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    val clipText = clipboardManager.getText()?.text?.trim().orEmpty()
                                    if (clipText.isNotEmpty()) {
                                        audioUrlInput = clipText
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentPaste,
                                    contentDescription = tr("Pegar enlace", "Paste link"),
                                    tint = AccentTeal
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentTeal,
                            unfocusedBorderColor = TextSecondary.copy(alpha = 0.4f),
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )

                    if (trimmedUrl.isNotBlank() && detectedPlatform != SocialPlatform.UNKNOWN) {
                        Text(
                            text = tr(
                                "Detectado: ${detectedPlatform.localizedName()}",
                                "Detected: ${detectedPlatform.localizedName()}"
                            ),
                            color = EmeraldLight,
                            fontSize = 12.sp
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            stopPlayback()
                            onAttachAudioFromUrl(trimmedUrl)
                            onDismiss()
                        },
                        enabled = hasValidUrl,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentTeal),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(tr("Extraer audio del enlace", "Extract audio from link"))
                    }
                }

                val sourceUrl = remember(stickerItem.name) { stickerItem.extractSourceUrl() }
                if (sourceUrl != null && onDownloadOriginalAudio != null) {
                    OutlinedButton(
                        onClick = {
                            stopPlayback()
                            onDownloadOriginalAudio()
                            onDismiss()
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentTeal),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = tr("Usar audio original del enlace", "Use original audio from link")
                        )
                    }
                }

                if (stickerItem.hasSound) {
                    OutlinedButton(
                        onClick = {
                            stopPlayback()
                            onRemoveAudio()
                            onDismiss()
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEA4335)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(tr("Quitar audio", "Remove audio"))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                stopPlayback()
                onDismiss()
            }) {
                Text(tr("Cerrar", "Close"), color = TextPrimary)
            }
        },
        containerColor = SurfaceDark
    )
}
