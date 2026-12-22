package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.SshClient
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Hilfsfunktionen rund um apt. Das Upgrade läuft auf dem Pi im Hintergrund (übersteht Verbindungsabbrüche). */
object AptUpdates {
    private const val LOG = "/run/picommand-apt.log" // /run: nur root darf dort Dateien anlegen
    private const val EXIT = "/run/picommand-apt.exit"

    data class Check(val packages: List<String>, val time: Long = System.currentTimeMillis())

    /** Zwischenspeicher je Gerät, damit nicht bei jedem Öffnen neu geprüft wird */
    val cache = mutableMapOf<String, Check>()

    suspend fun check(client: SshClient): Check {
        val r = client.exec("LC_ALL=C apt list --upgradable 2>/dev/null", 60_000)
        val pkgs = r.out.lines()
            .filter { it.contains("/") && !it.startsWith("Listing") }
            .map { it.substringBefore("/") }
        return Check(pkgs)
    }

    suspend fun refreshLists(client: SshClient) {
        client.exec(client.sudo("LC_ALL=C apt-get update -qq"), 5 * 60_000)
    }

    suspend fun isRunning(client: SshClient): Boolean =
        client.exec("[ -f $LOG ] && [ ! -f $EXIT ] && pgrep -x apt-get >/dev/null && echo RUN").out.contains("RUN")

    suspend fun start(client: SshClient) {
        val job = "(LC_ALL=C DEBIAN_FRONTEND=noninteractive apt-get update && " +
                "LC_ALL=C DEBIAN_FRONTEND=noninteractive apt-get -y " +
                "-o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold full-upgrade) " +
                "> $LOG 2>&1; echo \$? > $EXIT"
        val cmd = "rm -f $LOG $EXIT; nohup sh -c " + shQuote(job) + " >/dev/null 2>&1 &"
        val r = client.exec(client.sudo(cmd), 30_000)
        if (!r.ok) throw IllegalStateException(r.text.ifBlank { "sudo fehlgeschlagen" })
    }

    data class Progress(val text: String, val exit: Int?, val reboot: Boolean)

    suspend fun poll(client: SshClient, offset: Int): Progress {
        val r = client.exec(
            "tail -c +${offset + 1} $LOG 2>/dev/null; echo; echo '@@EXIT@@'; cat $EXIT 2>/dev/null; " +
                    "[ -f /var/run/reboot-required ] && echo '@@REBOOT@@'", 20_000
        )
        val out = r.out
        val idx = out.lastIndexOf("@@EXIT@@")
        if (idx < 0) return Progress("", null, false)
        val text = out.substring(0, idx).removeSuffix("\n").removeSuffix("\n")
        val tail = out.substring(idx + 8)
        val exit = tail.lines().map { it.trim() }.firstOrNull { it.toIntOrNull() != null }?.toInt()
        return Progress(text, exit, tail.contains("@@REBOOT@@"))
    }
}

/** Kleine Karte im Gerätemenü: zeigt verfügbare Updates an. */
@Composable
fun UpdatesBanner(device: Device) {
    val client = SshManager.get(device)
    var check by remember(device.id) { mutableStateOf(AptUpdates.cache[device.id]) }
    var running by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf(false) }

    LaunchedEffect(device.id) {
        val c = check
        if (c == null || System.currentTimeMillis() - c.time > 3600_000L) {
            runCatching { AptUpdates.check(client) }.getOrNull()?.let {
                AptUpdates.cache[device.id] = it
                check = it
            }
        }
        running = runCatching { AptUpdates.isRunning(client) }.getOrDefault(false)
    }

    val c = check ?: return
    val count = c.packages.size
    Card(
        Modifier.fillMaxWidth().clickable { dialog = true },
        colors = CardDefaults.cardColors(
            containerColor = if (count > 0 || running) Color(0xFF2A2310) else MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (count > 0 || running) Icons.Filled.SystemUpdateAlt else Icons.Filled.CheckCircle, null,
                tint = if (count > 0 || running) Amber else PiGreen
            )
            Text(
                when {
                    running -> tr("Update läuft gerade auf dem Pi …")
                    count == 0 -> tr("System ist aktuell")
                    count == 1 -> tr("1 Update verfügbar")
                    else -> tr("$count Updates verfügbar")
                },
                modifier = Modifier.weight(1f).padding(start = 10.dp),
                fontWeight = if (count > 0) FontWeight.SemiBold else FontWeight.Normal
            )
            Text(if (count > 0 || running) tr("Anzeigen") else tr("Prüfen"), color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge)
        }
    }

    if (dialog) {
        UpdatesDialog(
            device = device,
            client = client,
            initial = c,
            resume = running,
            onChecked = { AptUpdates.cache[device.id] = it; check = it },
            onDismiss = {
                dialog = false
                running = false
            }
        )
    }
}

@Composable
private fun UpdatesDialog(
    device: Device,
    client: SshClient,
    initial: AptUpdates.Check,
    resume: Boolean,
    onChecked: (AptUpdates.Check) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var check by remember { mutableStateOf(initial) }
    var busy by remember { mutableStateOf<String?>(null) }
    var log by remember { mutableStateOf("") }
    var phase by remember { mutableStateOf(if (resume) "running" else "list") } // list, running, done
    var exit by remember { mutableStateOf<Int?>(null) }
    var reboot by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val logScroll = rememberScrollState()

    LaunchedEffect(phase) {
        if (phase != "running") return@LaunchedEffect
        var offset = log.length
        while (phase == "running") {
            try {
                val p = AptUpdates.poll(client, offset)
                if (p.text.isNotEmpty()) {
                    log += p.text
                    offset += p.text.length
                }
                if (p.exit != null) {
                    exit = p.exit
                    reboot = p.reboot
                    phase = "done"
                    runCatching { AptUpdates.check(client) }.getOrNull()?.let { check = it; onChecked(it) }
                }
            } catch (e: Exception) {
                // Verbindung kurz weg – das Update läuft auf dem Pi weiter
            }
            delay(1500)
        }
    }
    LaunchedEffect(log) { logScroll.animateScrollTo(logScroll.maxValue) }

    AlertDialog(
        onDismissRequest = { if (busy == null) onDismiss() },
        title = {
            Text(
                when (phase) {
                    "running" -> tr("Update läuft …")
                    "done" -> if (exit == 0) tr("Update abgeschlossen") else tr("Update mit Fehler beendet")
                    else -> tr("Updates für ${device.displayName}")
                }
            )
        },
        text = {
            Column {
                when (phase) {
                    "list" -> {
                        if (check.packages.isEmpty()) {
                            Text(tr("Keine Updates gefunden. Mit „Neu prüfen“ werden zuerst die Paketlisten vom Server geladen."),
                                color = Muted, style = MaterialTheme.typography.bodySmall)
                        } else {
                            Text(tr("${check.packages.size} Paket(e) können aktualisiert werden:"),
                                style = MaterialTheme.typography.bodySmall)
                            Box(
                                Modifier.fillMaxWidth().heightIn(max = 260.dp).padding(top = 6.dp)
                                    .background(Color(0xFF0B0C0E), RoundedCornerShape(8.dp)).padding(8.dp)
                            ) {
                                Text(
                                    check.packages.joinToString("\n"),
                                    fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                                    modifier = Modifier.verticalScroll(rememberScrollState())
                                )
                            }
                        }
                    }
                    else -> {
                        if (phase == "running") {
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 8.dp))
                            Text(tr("Läuft auf dem Pi weiter, auch wenn du dieses Fenster schließt."),
                                color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        Box(
                            Modifier.fillMaxWidth().heightIn(max = 320.dp).padding(top = 6.dp)
                                .background(Color(0xFF0B0C0E), RoundedCornerShape(8.dp)).padding(8.dp)
                        ) {
                            Text(
                                log.takeLast(20_000).ifBlank { tr("Starte …") },
                                fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color(0xFFD7FFD0),
                                modifier = Modifier.verticalScroll(logScroll)
                            )
                        }
                        if (phase == "done" && reboot) {
                            Text(tr("Ein Neustart wird empfohlen, damit alle Updates wirksam werden."),
                                color = Amber, style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
                busy?.let {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp))
                    Text(it, color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                error?.let { Text(it, color = Danger, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            when (phase) {
                "list" -> if (check.packages.isNotEmpty()) {
                    TextButton(enabled = busy == null, onClick = {
                        busy = tr("Starte Update …")
                        error = null
                        scope.launch {
                            try {
                                AptUpdates.start(client)
                                log = ""
                                phase = "running"
                            } catch (e: Exception) {
                                error = friendlyError(e)
                            } finally {
                                busy = null
                            }
                        }
                    }) { Text(tr("Alle installieren")) }
                }
                "done" -> if (reboot) {
                    TextButton(onClick = {
                        scope.launch {
                            runCatching { client.exec(client.sudo("nohup sh -c 'sleep 1; reboot' >/dev/null 2>&1 &"), 10_000) }
                            SshManager.disconnect(device.id)
                            onDismiss()
                        }
                    }) { Text(tr("Jetzt neu starten")) }
                }
            }
        },
        dismissButton = {
            Row {
                if (phase == "list") {
                    TextButton(enabled = busy == null, onClick = {
                        busy = tr("Lade Paketlisten (kann etwas dauern) …")
                        error = null
                        scope.launch {
                            try {
                                AptUpdates.refreshLists(client)
                                val c = AptUpdates.check(client)
                                check = c
                                onChecked(c)
                            } catch (e: Exception) {
                                error = friendlyError(e)
                            } finally {
                                busy = null
                            }
                        }
                    }) { Text(tr("Neu prüfen")) }
                }
                TextButton(enabled = busy == null, onClick = onDismiss) { Text(tr("Schließen")) }
            }
        }
    )
}
