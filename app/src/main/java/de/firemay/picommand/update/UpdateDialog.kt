package de.firemay.picommand.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Zeigt ein verfügbares Update an, lädt es herunter und startet die Installation.
 * onSkip: "Diese Version überspringen" (nur beim automatischen Hinweis sinnvoll).
 */
@Composable
fun UpdateDialog(info: UpdateInfo, onDismiss: () -> Unit, onSkip: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var file by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var needsPermission by remember { mutableStateOf(false) }

    fun installNow(f: File) {
        if (!Updater.canInstall(context)) {
            needsPermission = true
            Updater.openInstallPermissionSettings(context)
        } else {
            needsPermission = false
            runCatching { Updater.install(context, f) }.onFailure { error = it.message }
        }
    }

    fun start() {
        error = null
        downloading = true
        scope.launch {
            try {
                val f = Updater.download(context, info) { p ->
                    scope.launch(Dispatchers.Main) { progress = p }
                }
                withContext(Dispatchers.Main) {
                    file = f
                    downloading = false
                    installNow(f)
                }
            } catch (e: Exception) {
                downloading = false
                error = e.message ?: "Download fehlgeschlagen"
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!downloading) onDismiss() },
        title = { Text("Update verfügbar") },
        text = {
            Column {
                Text("${info.title} (Build ${info.build})")
                Text(
                    "Installiert: ${Updater.currentVersionName(context)} (Build ${Updater.currentBuild(context)})" +
                            (if (info.size > 0) " · Download ${formatBytes(info.size)}" else ""),
                    color = Muted, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
                if (info.notes.isNotBlank()) {
                    Text("Neu:", style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.padding(top = 12.dp))
                    Text(
                        info.notes,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())
                    )
                }
                if (downloading) {
                    if (progress >= 0f) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
                        Text("${(progress * 100).toInt()} %", color = Muted, style = MaterialTheme.typography.bodySmall)
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 16.dp))
                    }
                }
                if (needsPermission) {
                    Text(
                        "Bitte erlaube PiCommand in den Einstellungen „Unbekannte Apps installieren“, " +
                                "komm zurück und tippe dann auf „Installieren“.",
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
                error?.let { Text(it, color = Danger, modifier = Modifier.padding(top = 12.dp)) }
            }
        },
        confirmButton = {
            val f = file
            when {
                downloading -> {}
                f != null -> TextButton(onClick = { installNow(f) }) { Text("Installieren") }
                else -> TextButton(onClick = { start() }) { Text("Jetzt aktualisieren") }
            }
        },
        dismissButton = {
            if (!downloading) {
                Column {
                    TextButton(onClick = onDismiss) { Text("Später") }
                    if (onSkip != null && file == null) {
                        TextButton(onClick = onSkip) { Text("Diese Version überspringen") }
                    }
                }
            }
        }
    )
}
