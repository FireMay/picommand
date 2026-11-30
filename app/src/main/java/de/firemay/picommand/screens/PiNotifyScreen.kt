package de.firemay.picommand.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.data.AppSettings
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.monitor.Monitor
import de.firemay.picommand.monitor.PiMessages
import de.firemay.picommand.ssh.Scripts
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ssh.writeFileCmd
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch

private const val NOTIFY_BIN = "/usr/local/bin/picommand-notify"
private const val NOTIFY_CONF = "/etc/picommand-notify.conf"
private const val BOOT_UNIT = "/etc/systemd/system/picommand-boot-notify.service"

@Composable
fun PiNotifyScreen(device: Device, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    val current = DeviceStore.devices.value.firstOrNull { it.id == device.id } ?: device
    var topic by remember { mutableStateOf(current.ntfyTopic) }
    var server by remember { mutableStateOf(AppSettings.ntfyServer) }
    var installed by remember { mutableStateOf<Boolean?>(null) }
    var bootMsg by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(device.id) {
        runCatching {
            val r = client.exec("[ -x $NOTIFY_BIN ] && [ -r $NOTIFY_CONF ] && echo INST; [ -f $BOOT_UNIT ] && echo BOOT", 15_000).out
            installed = r.contains("INST") && topic.isNotBlank()
            if (r.contains("INST")) bootMsg = r.contains("BOOT")
        }.onFailure { error = friendlyError(it); installed = false }
    }

    fun step(label: String, block: suspend () -> Unit) {
        busy = label; error = null; info = null
        scope.launch {
            try { block() } catch (e: Exception) { error = friendlyError(e) } finally { busy = null }
        }
    }

    fun setup() = step(tr("Richte ein …")) {
        AppSettings.ntfyServer = server.ifBlank { "https://ntfy.sh" }
        server = AppSettings.ntfyServer
        val t = topic.ifBlank { PiMessages.newTopic() }
        val conf = "# Erstellt von PiCommand\nSERVER=" + shQuote(AppSettings.ntfyServer) + "\nTOPIC=" + shQuote(t) + "\n"
        val unit = """
            [Unit]
            Description=PiCommand: Meldung beim Hochfahren
            After=network-online.target
            Wants=network-online.target

            [Service]
            Type=oneshot
            ExecStartPre=/bin/sleep 10
            ExecStart=$NOTIFY_BIN "${tr("Pi ist hochgefahren").replace("\"", "")}"

            [Install]
            WantedBy=multi-user.target
        """.trimIndent() + "\n"
        val cmds = mutableListOf(
            "command -v curl >/dev/null || (apt-get install -y curl >/dev/null 2>&1)",
            writeFileCmd(NOTIFY_CONF, conf, "644"),
            writeFileCmd(NOTIFY_BIN, Scripts.get("notify.sh"), "755")
        )
        if (bootMsg) {
            cmds += writeFileCmd(BOOT_UNIT, unit)
            cmds += "systemctl daemon-reload && systemctl enable picommand-boot-notify.service >/dev/null 2>&1"
        } else {
            cmds += "systemctl disable picommand-boot-notify.service >/dev/null 2>&1; rm -f $BOOT_UNIT; systemctl daemon-reload"
        }
        cmds += "echo '@@OK@@'"
        val r = client.exec(client.sudo(cmds.joinToString(" && ")), 120_000)
        if (!r.out.contains("@@OK@@")) throw IllegalStateException(r.text.ifBlank { tr("Einrichtung fehlgeschlagen") })
        val fresh = DeviceStore.devices.value.firstOrNull { it.id == device.id }?.ntfyTopic.isNullOrBlank()
        DeviceStore.update(device.id) { it.copy(ntfyTopic = t) }
        if (fresh) PiMessages.resetSince(device.copy(ntfyTopic = t))
        topic = t
        installed = true
        Monitor.schedule(ctx)
        info = tr("Eingerichtet. Schick zum Ausprobieren eine Testmeldung.")
    }

    PiScaffold(title = tr("Meldungen vom Pi"), subtitle = device.displayName, onBack = onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        when (installed) {
                            null -> tr("Status wird geprüft …")
                            true -> tr("● Eingerichtet")
                            false -> tr("○ Nicht eingerichtet")
                        },
                        color = if (installed == true) PiGreen else Muted
                    )
                    Text(
                        tr("Dein Pi kann dir selbst Nachrichten schicken – aus Skripten, Zeitplänen oder beim Hochfahren. " +
                                "PiCommand nutzt dafür den kostenlosen Dienst ntfy und ruft neue Meldungen beim Öffnen und " +
                                "bei der Hintergrundprüfung ab (bis zu 15 Minuten verzögert)."),
                        color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            Row(Modifier.fillMaxWidth().clickable { bootMsg = !bootMsg }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(bootMsg, { bootMsg = it })
                Text(tr("Melden, wenn der Pi hochgefahren ist"))
            }
            OutlinedTextField(
                server, { server = it.trim() }, singleLine = true, label = { Text(tr("ntfy-Server")) },
                supportingText = { Text(tr("Standard: https://ntfy.sh – oder dein eigener ntfy-Server")) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth()
            )

            busy?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(it, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            error?.let { Text(it, color = Danger) }
            info?.let { Text(it, color = PiGreen) }

            Button(enabled = busy == null, onClick = { setup() }) {
                Text(if (installed == true) tr("Aktualisieren") else tr("Einrichten"))
            }

            if (installed == true && topic.isNotBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = busy == null, onClick = {
                        step(tr("Sende …")) {
                            val r = client.exec("$NOTIFY_BIN ${shQuote(tr("Testmeldung von PiCommand ✓"))} ${shQuote(device.displayName)} 2>&1", 30_000)
                            if (!r.ok) throw IllegalStateException(r.text.ifBlank { tr("Senden fehlgeschlagen") })
                            info = tr("Gesendet. Tippe auf „Jetzt abrufen“ oder warte auf die nächste Prüfung.")
                        }
                    }) { Text(tr("Testmeldung senden")) }
                    OutlinedButton(enabled = busy == null, onClick = {
                        step(tr("Rufe ab …")) {
                            val n = PiMessages.poll(ctx)
                            info = if (n == 0) tr("Keine neuen Meldungen.") else tr("$n neue Meldung(en).")
                        }
                    }) { Text(tr("Jetzt abrufen")) }
                }
                OutlinedButton(onClick = { subscribeInNtfy(ctx, topic) }) { Text(tr("In ntfy abonnieren (sofortige Meldungen)")) }

                Text(tr("So benutzt du es"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                Text(tr("In eigenen Skripten, im Terminal oder in Zeitplänen:"), color = Muted, style = MaterialTheme.typography.bodySmall)
                SelectionContainer {
                    Text(
                        "picommand-notify \"" + tr("Backup fertig") + "\"\npicommand-notify \"" + tr("Pumpe läuft trocken!") + "\" \"" +
                                tr("Garten") + "\" 5",
                        fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color(0xFFD7FFD0),
                        modifier = Modifier.fillMaxWidth().background(Color(0xFF0B0C0E), RoundedCornerShape(8.dp)).padding(10.dp)
                    )
                }
                Text(tr("Zweiter Wert = Titel, dritter = Wichtigkeit (1–5)."), color = Muted, style = MaterialTheme.typography.bodySmall)
                Text(
                    tr("Thema: ") + topic + "\n" + tr("Wer das Thema kennt, kann die Meldungen mitlesen – nicht weitergeben."),
                    color = Muted, style = MaterialTheme.typography.bodySmall
                )
                TextButton(enabled = busy == null, onClick = {
                    step(tr("Entferne …")) {
                        client.exec(client.sudo(
                            "systemctl disable picommand-boot-notify.service >/dev/null 2>&1; rm -f $BOOT_UNIT $NOTIFY_BIN $NOTIFY_CONF; systemctl daemon-reload; true"
                        ), 30_000)
                        DeviceStore.update(device.id) { it.copy(ntfyTopic = "") }
                        topic = ""
                        installed = false
                        Monitor.schedule(ctx)
                        info = tr("Entfernt.")
                    }
                }) { Text(tr("Entfernen"), color = Danger) }
            }
            Text("", Modifier.padding(bottom = 24.dp))
        }
    }
}

/** Öffnet das Thema in der ntfy-App (falls installiert), sonst im Browser; kopiert die Adresse zusätzlich. */
private fun subscribeInNtfy(ctx: Context, topic: String) {
    val url = PiMessages.topicUrl(topic)
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("ntfy", url))
    val host = url.removePrefix("https://").removePrefix("http://")
    val app = Intent(Intent.ACTION_VIEW, Uri.parse("ntfy://$host")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        ctx.startActivity(app)
    } catch (e: Exception) {
        Toast.makeText(ctx, tr("ntfy-App nicht gefunden – Adresse wurde kopiert."), Toast.LENGTH_LONG).show()
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
