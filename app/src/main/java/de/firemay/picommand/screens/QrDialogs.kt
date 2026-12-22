package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.app.Activity
import android.graphics.Bitmap
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.QrShare
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Zeigt ein Gerät als QR-Code samt Code an (läuft nach 2 Minuten ab). */
@Composable
fun QrShareDialog(device: Device, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val code = remember { QrShare.newCode() }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var secondsLeft by remember { mutableIntStateOf(120) }

    // Bildschirm während der Anzeige hell und an lassen, Screenshots verhindern
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    LaunchedEffect(Unit) {
        try {
            bitmap = withContext(Dispatchers.Default) { QrShare.bitmap(QrShare.encode(device, code)) }
        } catch (e: Exception) {
            error = tr("QR-Code konnte nicht erstellt werden (zu viele Daten?). Nutze stattdessen die Sicherung. (${e.message})")
        }
    }
    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            delay(1000)
            secondsLeft--
        }
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("${device.displayName} teilen")) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    tr("Auf dem anderen Gerät in PiCommand ⋮ → „QR-Code scannen“ wählen und dann diesen Code eingeben:"),
                    style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = TextAlign.Center
                )
                Text(
                    code.chunked(5).joinToString(" "),
                    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 26.sp,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White, RoundedCornerShape(12.dp)).padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val b = bitmap
                    when {
                        b != null -> Image(b.asImageBitmap(), tr("QR-Code"), Modifier.fillMaxWidth().aspectRatio(1f))
                        error != null -> Text(error ?: "", color = Danger)
                        else -> CircularProgressIndicator()
                    }
                }
                Text(
                    tr("Enthält Benutzer, Passwort und Schlüssel – nur verschlüsselt, ohne den Code nutzlos. ") +
                            tr("Läuft ab in $secondsLeft s."),
                    style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Fertig")) } }
    )
}

/** Fragt nach dem gescannten QR-Code den Code ab. */
@Composable
fun QrCodeEntryDialog(onDismiss: () -> Unit, onSubmit: (String) -> String?) {
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Code eingeben")) },
        text = {
            Column {
                Text(tr("Gib den Code ein, der auf dem anderen Gerät neben dem QR-Code steht."),
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                OutlinedTextField(
                    code, { code = it.uppercase().filter { c -> c in 'A'..'Z' || c in '0'..'9' }.take(QrShare.CODE_LENGTH); error = null },
                    singleLine = true, label = { Text("Code") },
                    keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Characters, keyboardType = KeyboardType.Password),
                    textStyle = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.padding(top = 8.dp)
                )
                error?.let { Text(it, color = Danger, modifier = Modifier.padding(top = 6.dp)) }
            }
        },
        confirmButton = {
            TextButton(enabled = code.length == QrShare.CODE_LENGTH || (code.length == 6 && code.all(Char::isDigit)), onClick = { error = onSubmit(code) }) { Text(tr("Übernehmen")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) } }
    )
}
