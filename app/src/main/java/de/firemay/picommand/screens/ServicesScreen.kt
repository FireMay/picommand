package de.firemay.picommand.screens

import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Checkbox
import androidx.compose.material.icons.filled.Add
import de.firemay.picommand.i18n.tr

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.SshClient
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.ErrorCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.OutputDialog
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch

data class ServiceUnit(val name: String, val load: String, val active: String, val sub: String, val description: String)

/** Führt einen Befehl aus; schlägt er wegen Rechten fehl, nochmal mit sudo. */
suspend fun SshClient.execMaybeSudo(cmd: String, timeoutMs: Long = 30_000) =
    exec(cmd, timeoutMs).let { r -> if (r.ok) r else exec(sudo(cmd), timeoutMs) }

@Composable
fun ServicesScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var units by remember { mutableStateOf<List<ServiceUnit>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("running") } // running, all, failed
    var refresh by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<ServiceUnit?>(null) }
    var output by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var running by remember { mutableStateOf(false) }
    var create by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        loading = true
        try {
            val r = client.exec("systemctl list-units --type=service --all --no-legend --no-pager --plain", 20_000)
            units = r.out.lines().mapNotNull { l ->
                val p = l.trim().split(Regex("\\s+"), limit = 5)
                if (p.size < 4 || !p[0].endsWith(".service")) null
                else ServiceUnit(p[0], p[1], p[2], p[3], p.getOrElse(4) { "" })
            }.sortedBy { it.name.lowercase() }
            error = if (!r.ok && units.isEmpty()) r.text.ifBlank { "systemctl nicht verfügbar" } else null
        } catch (e: Exception) {
            error = friendlyError(e)
        }
        loading = false
    }

    fun action(u: ServiceUnit, verb: String) {
        output = "${u.name}: $verb" to null
        running = true
        scope.launch {
            val text = try {
                val r = client.exec(client.sudo("systemctl $verb ${shQuote(u.name)}"), 60_000)
                if (r.ok) tr("Erledigt.") + (if (r.text.isNotBlank()) "\n\n" + r.text else "") else tr("Fehler (Exit ${r.code}):\n${r.text}")
            } catch (e: Exception) {
                friendlyError(e)
            }
            output = "${u.name}: $verb" to text
            running = false
            refresh++
        }
    }

    fun showStatus(u: ServiceUnit) {
        output = u.name to null
        running = true
        scope.launch {
            val text = try {
                client.execMaybeSudo("systemctl status ${shQuote(u.name)} --no-pager -n 40 -l", 20_000).text
            } catch (e: Exception) {
                friendlyError(e)
            }
            output = u.name to text
            running = false
        }
    }

    val shown = units.filter {
        (when (mode) {
            "running" -> it.sub == "running"
            "failed" -> it.active == "failed"
            else -> true
        }) && (filter.isBlank() || it.name.contains(filter, true) || it.description.contains(filter, true))
    }

    PiScaffold(
        title = tr("Dienste"),
        subtitle = tr("${shown.size} von ${units.size} · ${device.displayName}"),
        onBack = onBack,
        actions = {
            IconButton(onClick = { create = true }) { Icon(Icons.Filled.Add, tr("Eigenen Dienst anlegen")) }
            IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            OutlinedTextField(
                filter, { filter = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                placeholder = { Text(tr("Dienst suchen")) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(mode == "running", { mode = "running" }, { Text(tr("Laufend")) })
                FilterChip(mode == "failed", { mode = "failed" }, { Text(tr("Fehlgeschlagen (${units.count { it.active == "failed" }})")) })
                FilterChip(mode == "all", { mode = "all" }, { Text(tr("Alle")) })
            }
            error?.let { ErrorCard(it, Modifier.padding(12.dp)) }
            LazyColumn {
                items(shown, key = { it.name }) { u ->
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = u }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val c = when {
                            u.active == "failed" -> Danger
                            u.sub == "running" -> PiGreen
                            u.active == "active" -> Amber
                            else -> Muted
                        }
                        Box(Modifier.size(10.dp).background(c, CircleShape))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(u.name.removeSuffix(".service"), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(u.description, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("${u.active}/${u.sub}", color = c, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                }
            }
        }
    }

    selected?.let { u ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(u.name.removeSuffix(".service")) },
            text = {
                Column {
                    Text(u.description)
                    Text(tr("Status: ${u.active} / ${u.sub}"), color = Muted, modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState())) {
                        TextButton(onClick = { selected = null; showStatus(u) }) { Text("Details") }
                        TextButton(onClick = { selected = null; action(u, "start") }) { Text("Start") }
                        TextButton(onClick = { selected = null; action(u, "restart") }) { Text(tr("Neustart")) }
                        TextButton(onClick = { selected = null; action(u, "stop") }) { Text(tr("Stopp"), color = Danger) }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton(onClick = { selected = null; action(u, "enable") }) { Text(tr("Autostart an")) }
                        TextButton(onClick = { selected = null; action(u, "disable") }) { Text(tr("Autostart aus")) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text(tr("Schließen")) } }
        )
    }
    output?.let { (title, text) ->
        OutputDialog(title, text, running, onDismiss = { if (!running) output = null })
    }
    if (create) {
        NewServiceDialog(device, onDismiss = { create = false }, onCreate = { name, unit ->
            create = false
            output = tr("Dienst $name anlegen") to null
            running = true
            scope.launch {
                val text = try {
                    val f = "/etc/systemd/system/$name.service"
                    val r = client.exec(client.sudo(
                        "if [ -e $f ]; then echo '@@EXISTS@@'; exit 0; fi; " +
                            de.firemay.picommand.ssh.b64Pipe(unit) + " > $f && systemctl daemon-reload && systemctl enable --now $name.service; " +
                            "sleep 2; systemctl --no-pager --lines=15 status $name.service"), 60_000)
                    if (r.out.contains("@@EXISTS@@")) tr("Es gibt schon einen Dienst mit dem Namen „$name“. Bitte einen anderen Namen wählen.")
                    else tr("Angelegt: $f\nDer Dienst startet ab jetzt bei jedem Hochfahren automatisch.\n\n") + r.text
                } catch (e: Exception) { tr("Fehler: ") + friendlyError(e) }
                output = output?.first.orEmpty() to text
                running = false
                refresh++
            }
        })
    }
}

/** Formular für einen eigenen systemd-Dienst (Autostart für ein Skript oder Programm) */
@Composable
private fun NewServiceDialog(device: Device, onDismiss: () -> Unit, onCreate: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var cmd by remember { mutableStateOf("") }
    var user by remember { mutableStateOf(device.user) }
    var dir by remember { mutableStateOf("") }
    var restart by remember { mutableStateOf(true) }
    var network by remember { mutableStateOf(true) }
    val cleanName = name.lowercase().replace(' ', '-').filter { it.isLetterOrDigit() || it in "-_" }
    val valid = cleanName.isNotBlank() && cmd.trim().startsWith("/")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Eigener Autostart-Dienst")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Startet ein Skript oder Programm automatisch beim Hochfahren und hält es am Laufen."),
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                OutlinedTextField(name, { name = it }, label = { Text(tr("Name")) }, singleLine = true,
                    supportingText = { Text(if (cleanName.isBlank()) tr("z. B. mein-skript") else "$cleanName.service") })
                OutlinedTextField(desc, { desc = it }, label = { Text(tr("Beschreibung (optional)")) }, singleLine = true)
                OutlinedTextField(cmd, { cmd = it }, label = { Text(tr("Befehl")) },
                    supportingText = { Text(tr("Mit vollem Pfad, z. B. /usr/bin/python3 /home/pi/skript.py")) },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace))
                OutlinedTextField(user, { user = it.trim() }, label = { Text(tr("Läuft als Benutzer")) }, singleLine = true)
                OutlinedTextField(dir, { dir = it.trim() }, label = { Text(tr("Arbeitsordner (optional)")) }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(restart, { restart = it }); Text(tr("Bei Absturz automatisch neu starten"))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(network, { network = it }); Text(tr("Erst starten, wenn das Netzwerk da ist"))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                val unit = buildString {
                    appendLine("[Unit]")
                    appendLine("Description=" + desc.ifBlank { cleanName }.replace('\n', ' '))
                    if (network) { appendLine("Wants=network-online.target"); appendLine("After=network-online.target") }
                    appendLine()
                    appendLine("[Service]")
                    appendLine("ExecStart=" + cmd.trim().replace('\n', ' '))
                    if (user.isNotBlank() && user != "root") appendLine("User=$user")
                    if (dir.isNotBlank()) appendLine("WorkingDirectory=$dir")
                    if (restart) { appendLine("Restart=on-failure"); appendLine("RestartSec=5") }
                    appendLine()
                    appendLine("[Install]")
                    appendLine("WantedBy=multi-user.target")
                }
                onCreate(cleanName, unit)
            }) { Text(tr("Anlegen & starten")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) } }
    )
}
