package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.ErrorCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val resolutions = listOf("640x480", "1280x720", "1920x1080", "2592x1944")

@Composable
fun CameraScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var jpeg by remember { mutableStateOf<ByteArray?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf(false) }
    var resolution by remember { mutableStateOf("1280x720") }
    var trigger by remember { mutableIntStateOf(0) }
    var lastTime by remember { mutableStateOf<String?>(null) }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.GERMANY) }

    suspend fun capture() {
        loading = true
        try {
            val (w, h) = resolution.split("x")
            val (bytes, r) = client.execBytes(client.scriptCommand("camera.sh", w, h), 30_000)
            if (r.code == 0 && bytes.size > 100) {
                val bmp = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                if (bmp != null) {
                    bitmap = bmp
                    jpeg = bytes
                    lastTime = timeFmt.format(Date())
                    error = null
                } else {
                    error = tr("Bild konnte nicht gelesen werden.")
                }
            } else {
                error = r.err.ifBlank { tr("Keine Bilddaten erhalten (Exit ${r.code}). Ist die Kamera angeschlossen und aktiviert?") }
            }
        } catch (e: Exception) {
            error = friendlyError(e)
        }
        loading = false
    }

    LaunchedEffect(trigger) { if (trigger > 0) capture() }
    LaunchedEffect(live) {
        while (live && isActive) {
            capture()
            delay(500)
        }
    }

    PiScaffold(title = tr("Kamera"), subtitle = device.displayName, onBack = onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(Color.Black, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center
            ) {
                val b = bitmap
                if (b != null) {
                    Image(b.asImageBitmap(), tr("Kamerabild"), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                } else if (!loading) {
                    Text(tr("Noch kein Bild"), color = Muted)
                }
                if (loading && b == null) CircularProgressIndicator()
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    lastTime?.let { tr("Aufgenommen $it") + if (live) tr(" · Live") else "" } ?: "",
                    color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f)
                )
                if (loading && bitmap != null) CircularProgressIndicator(Modifier.padding(4.dp), strokeWidth = 2.dp)
            }
            error?.let { ErrorCard(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { trigger++ }, enabled = !loading && !live, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.CameraAlt, null); Text(tr("Foto"), Modifier.padding(start = 6.dp))
                }
                OutlinedButton(onClick = { live = !live }, modifier = Modifier.weight(1f)) {
                    Icon(if (live) Icons.Filled.Pause else Icons.Filled.PlayArrow, null)
                    Text(if (live) tr("Stopp") else "Live", Modifier.padding(start = 6.dp))
                }
                OutlinedButton(
                    enabled = jpeg != null,
                    onClick = {
                        val data = jpeg ?: return@OutlinedButton
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                runCatching {
                                    val name = "PiCommand_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.GERMANY).format(Date()) + ".jpg"
                                    val values = ContentValues().apply {
                                        put(MediaStore.Images.Media.DISPLAY_NAME, name)
                                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PiCommand")
                                    }
                                    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                                        ?: throw IllegalStateException(tr("Kein Speicherort"))
                                    context.contentResolver.openOutputStream(uri)?.use { it.write(data) }
                                }.isSuccess
                            }
                            Toast.makeText(context, if (ok) tr("In Galerie gespeichert (Bilder/PiCommand)") else tr("Speichern fehlgeschlagen"), Toast.LENGTH_SHORT).show()
                        }
                    }
                ) { Icon(Icons.Filled.SaveAlt, tr("Speichern")) }
            }
            Text(tr("Auflösung"), style = MaterialTheme.typography.labelMedium, color = Muted)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                resolutions.forEach { r ->
                    FilterChip(selected = resolution == r, onClick = { resolution = r }, label = { Text(r) })
                }
            }
            Text(
                tr("Unterstützt Raspberry-Pi-Kameramodule (rpicam/libcamera, ältere raspistill) und USB-Webcams über fswebcam. ") +
                        tr("Live-Modus nimmt fortlaufend Einzelbilder auf (ca. 1 Bild pro 1–2 Sekunden)."),
                color = Muted, style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
