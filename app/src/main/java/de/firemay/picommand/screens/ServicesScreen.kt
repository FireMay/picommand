package de.firemay.picommand.screens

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
        actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) } }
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
}
