package com.stickerforge.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.stickerforge.app.util.tr

@Composable
fun LegalDisclaimerDialog(
    onAccept: () -> Unit,
    onCloseApp: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        ),
        title = {
            Text(
                text = tr("Aviso de uso y responsabilidad", "Terms of Use & Disclaimer"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr(
                        "Stickers ZNK es una herramienta de creacion pensada para contenido propio o material sobre el cual tengas permiso de uso.",
                        "Stickers ZNK is a creation tool intended for your own media or content you have permission to use."
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = tr(
                        "Al importar fotos, videos, audio o enlaces de redes sociales, eres el unico responsable de respetar los derechos de autor, permisos de terceros y las leyes aplicables.",
                        "When importing photos, videos, audio, or social media links, you are solely responsible for respecting copyright, third-party permissions, and applicable laws."
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = tr(
                        "Esta es una aplicacion independiente de codigo abierto y no esta afiliada con WhatsApp LLC, Meta ni ninguna red social.",
                        "This is an independent open-source app and is not affiliated with WhatsApp LLC, Meta, or any social media platform."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onCloseApp) {
                Text(tr("Cerrar", "Close"))
            }
        },
        confirmButton = {
            Button(onClick = onAccept) {
                Text(tr("Aceptar y continuar", "Accept & Continue"))
            }
        }
    )
}
