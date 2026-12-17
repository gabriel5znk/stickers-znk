package com.stickerforge.app.ui.components

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stickerforge.app.R
import com.stickerforge.app.model.PackSortOption
import com.stickerforge.app.model.StickerPack
import com.stickerforge.app.model.sortedByOption
import com.stickerforge.app.ui.theme.AccentTeal
import com.stickerforge.app.ui.theme.AnimatedPurple
import com.stickerforge.app.ui.theme.CardDark
import com.stickerforge.app.ui.theme.EmeraldLight
import com.stickerforge.app.ui.theme.EmeraldPrimary
import com.stickerforge.app.ui.theme.SurfaceDark
import com.stickerforge.app.ui.theme.TextPrimary
import com.stickerforge.app.ui.theme.TextSecondary
import com.stickerforge.app.ui.theme.WarningAmber
import com.stickerforge.app.util.tr

sealed class SharedMediaPayload {
    data class TextUrl(val url: String) : SharedMediaPayload()
    data class SingleMedia(val uri: Uri, val isVideo: Boolean) : SharedMediaPayload()
    data class MultipleImages(val uris: List<Uri>) : SharedMediaPayload()
}

@Composable
fun ShareTargetPackDialog(
    payload: SharedMediaPayload,
    packs: List<StickerPack>,
    sortOption: PackSortOption = PackSortOption.CREATED_DESC,
    onSelectSortOption: (PackSortOption) -> Unit = {},
    onDismiss: () -> Unit,
    onSelectPack: (targetPackId: String, keepAudio: Boolean) -> Unit,
    onCreatePackAndImport: (name: String, isAnimated: Boolean, keepAudio: Boolean) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var newPackName by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var keepAudio by remember { mutableStateOf(false) }

    // Determinar si el payload requiere paquete animado
    val isLikelyVideo = when (payload) {
        is SharedMediaPayload.SingleMedia -> payload.isVideo
        is SharedMediaPayload.MultipleImages -> false
        is SharedMediaPayload.TextUrl -> true // URLs de video comunes
    }

    if (showCreateDialog) {
        var createAsAnimated by remember { mutableStateOf(isLikelyVideo) }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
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
                        text = tr("Elige un nombre para el paquete receptor:", "Choose a name for the destination pack:"),
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = newPackName,
                        onValueChange = { newPackName = it },
                        label = { Text(tr("Nombre del paquete", "Pack name")) },
                        placeholder = { Text(tr("Ej: Compartidos", "e.g. Shared")) },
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
                        showCreateDialog = false
                        onCreatePackAndImport(nameToUse, createAsAnimated, keepAudio)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
                ) {
                    Text(tr("Crear e Importar", "Create & Import"), color = SurfaceDark, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text(tr("Cancelar", "Cancel"), color = TextSecondary)
                }
            },
            containerColor = SurfaceDark
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = null,
                    tint = EmeraldLight,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.share_import_title),
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    fontSize = 18.sp
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.share_import_subtitle),
                    fontSize = 13.sp,
                    color = TextSecondary
                )

                if (isLikelyVideo) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { keepAudio = !keepAudio }
                            .padding(top = 6.dp),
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
                            text = tr("Conservar audio original", "Keep original audio"),
                            color = TextPrimary,
                            fontSize = 13.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (packs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("No tienes paquetes creados todavia. Crea uno a continuacion.", "You have no packs created yet. Create one below."),
                            fontSize = 13.sp,
                            color = TextSecondary
                        )
                    }
                } else {
                    PackSearchAndSortBar(
                        searchQuery = searchQuery,
                        onSearchQueryChange = { searchQuery = it },
                        sortOption = sortOption,
                        onSelectSortOption = onSelectSortOption
                    )

                    val displayedPacks = remember(packs, searchQuery, sortOption) {
                        packs.filter {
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
                                text = tr(
                                    "No se encontraron paquetes que coincidan con \"${searchQuery.trim()}\".",
                                    "No packs found matching \"${searchQuery.trim()}\"."
                                ),
                                fontSize = 12.sp,
                                color = TextSecondary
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
                                .heightIn(max = 260.dp)
                                .verticalScroll(listScrollState)
                        ) {
                            displayedPacks.forEach { pack ->
                            val isFull = pack.count >= 30
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clickable(enabled = !isFull) {
                                        onSelectPack(pack.id, keepAudio)
                                    },
                                shape = RoundedCornerShape(8.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isFull) CardDark.copy(alpha = 0.5f) else CardDark
                                ),
                                border = BorderStroke(1.dp, if (isFull) Color.Transparent else Color(0xFF2A3942))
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
                                            text = pack.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = if (isFull) TextSecondary else TextPrimary,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${pack.count} / 30 stickers • " + if (pack.isAnimated) tr("Animado", "Animated") else tr("Estatico", "Static"),
                                            fontSize = 11.sp,
                                            color = if (pack.isAnimated) AnimatedPurple else AccentTeal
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

                OutlinedButton(
                    onClick = { showCreateDialog = true },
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
                        text = tr("+ Crear Nuevo Paquete", "+ Create New Pack"),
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
