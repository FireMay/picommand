package de.firemay.picommand.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.data.Device
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

/** Was fehlt und wie man es installiert. */
data class MissingTool(
    val title: String,
    val text: String,
    val note: String? = null,
    val installLabel: String? = null,
    /** Shell-Befehl, wird mit sudo ausgeführt */
    val installCmd: String? = null,
    val rebootAfter: Boolean = false,
    val helpSlug: String? = null
)

/**
 * Freundlicher Hinweis „X ist nicht installiert“ mit Erklärung, optionalem Warnhinweis,
 * Installieren-Knopf und Link zur Anleitung.
 */
@Composable
fun MissingToolCard(
    device: Device,
    tool: MissingTool,
    modifier: Modifier = Modifier,
    onHelp: ((String) -> Unit)? = null,
    onInstalled: () -> Unit = {}
) {
    var installing by remember { mutableStateOf(false) }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Info, null, tint = Amber)
                Text(tool.title, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Text(tool.text, style = MaterialTheme.typography.bodyMedium)
            tool.note?.let {
                Row(
                    Modifier.fillMaxWidth().background(Color(0x33FFB300), RoundedCornerShape(10.dp)).padding(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Filled.WarningAmber, null, tint = Amber)
                    Text(it, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tool.installCmd != null) {
                    Button(onClick = { installing = true }) {
                        Icon(Icons.Filled.Download, null)
                        Text(tool.installLabel ?: tr("Installieren"), Modifier.padding(start = 6.dp))
                    }
                }
                if (tool.helpSlug != null && onHelp != null) {
                    OutlinedButton(onClick = { onHelp(tool.helpSlug) }) { Text(tr("Mehr erfahren")) }
                }
            }
        }
    }
    if (installing && tool.installCmd != null) {
        InstallDialog(device, tool.installLabel ?: tr("Installieren"), tool.installCmd, tool.rebootAfter,
            onClose = { ok -> installing = false; if (ok) onInstalled() })
    }
}

/** Führt eine Installation per sudo aus und zeigt Fortschritt und Ergebnis. */
@Composable
fun InstallDialog(device: Device, title: String, command: String, rebootAfter: Boolean, onClose: (Boolean) -> Unit) {
    val client = SshManager.get(device)
    var running by remember { mutableStateOf(true) }
    var ok by remember { mutableStateOf(false) }
    var output by remember { mutableStateOf("") }
    var rebooting by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            val r = client.exec(client.sudo("export DEBIAN_FRONTEND=noninteractive; ($command) 2>&1"), 20 * 60_000)
            ok = r.ok
            output = r.text.takeLast(3000)
        } catch (e: Exception) {
            ok = false
            output = friendlyError(e)
        }
        running = false
    }

    AlertDialog(
        onDismissRequest = { if (!running) onClose(ok) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    running -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(tr("Wird installiert … Das kann je nach Pi und Internetverbindung einige Minuten dauern. Bitte die App offen lassen."))
                    }
                    ok -> Text(
                        if (rebootAfter) tr("Installation abgeschlossen. Damit alles richtig funktioniert, sollte der Pi jetzt einmal neu starten.")
                        else tr("Installation abgeschlossen."),
                        color = PiGreen
                    )
                    else -> Text(tr("Die Installation ist fehlgeschlagen. Die letzten Meldungen vom Pi:"), color = Danger)
                }
                if (!running && output.isNotBlank()) {
                    Box(
                        Modifier.fillMaxWidth().heightIn(max = 260.dp)
                            .background(Color(0xFF0B0C0E), RoundedCornerShape(8.dp)).padding(8.dp)
                    ) {
                        SelectionContainer {
                            Text(output, Modifier.verticalScroll(rememberScrollState()), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color.White)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!running) {
                if (ok && rebootAfter) {
                    TextButton(enabled = !rebooting, onClick = {
                        rebooting = true
                        rebootPi(device)
                        onClose(true)
                    }) { Text(tr("Jetzt neu starten")) }
                } else {
                    TextButton(onClick = { onClose(ok) }) { Text("OK") }
                }
            }
        },
        dismissButton = {
            if (!running && ok && rebootAfter) TextButton(onClick = { onClose(true) }) { Text(tr("Später")) }
        }
    )
}

@OptIn(DelicateCoroutinesApi::class)
private fun rebootPi(device: Device) {
    GlobalScope.launch {
        val client = SshManager.get(device)
        runCatching { client.exec(client.sudo("nohup sh -c 'sleep 1; reboot' >/dev/null 2>&1 &"), 15_000) }
        SshManager.disconnect(device.id)
    }
}
