package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.ErrorCard
import de.firemay.picommand.ui.MissingTool
import de.firemay.picommand.ui.MissingToolCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.OutputDialog
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch
import org.json.JSONObject

data class Container(val id: String, val name: String, val image: String, val state: String, val status: String, val ports: String)

@Composable
fun DockerScreen(device: Device, onBack: () -> Unit, onHelp: (String) -> Unit = {}) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    var containers by remember { mutableStateOf<List<Container>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var useSudo by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Container?>(null) }
    var output by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var running by remember { mutableStateOf(false) }
    var missing by remember { mutableStateOf<MissingTool?>(null) }

    fun docker(args: String): String = if (useSudo) client.sudo("docker $args") else "docker $args"

    LaunchedEffect(refresh) {
        loading = true
        try {
            val check = client.exec("command -v docker >/dev/null 2>&1 && echo YES || echo NO")
            if (check.out.trim() != "YES") {
                error = null
                containers = emptyList()
                val hw = client.exec("uname -m; awk '/MemTotal/ {print int(\$2/1024)}' /proc/meminfo").out.lines()
                val arch = hw.getOrNull(0)?.trim().orEmpty()
                val memMb = hw.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
                val note = when {
                    arch == "armv6l" -> tr("Dieser Pi hat einen älteren ARMv6-Prozessor (z. B. Pi Zero oder Pi 1). Docker wird dafür nicht mehr offiziell unterstützt – die Installation klappt meist nicht oder Container laufen nicht.")
                    memMb in 1..1024 -> tr("Dieser Pi hat nur $memMb MB Arbeitsspeicher. Docker läuft darauf, aber für mehr als ein, zwei kleine Container wird es eng.")
                    else -> null
                }
                missing = MissingTool(
                    title = tr("Docker ist nicht installiert"),
                    text = tr("Auf diesem Pi läuft noch kein Docker. Mit Docker startest du Programme wie Pi-hole, Home Assistant oder Nextcloud als fertige „Container“, ohne sie einzeln einrichten zu müssen.\n\nSobald Docker installiert ist, siehst du hier alle Container und kannst sie starten, stoppen, neu starten und ihre Logs ansehen.\n\nDie Installation nutzt das offizielle Skript von Docker und dauert einige Minuten. Danach sollte der Pi einmal neu starten."),
                    note = note,
                    installLabel = tr("Docker installieren"),
                    installCmd = "command -v curl >/dev/null || (apt-get update -qq && apt-get install -y curl); " +
                        "curl -fsSL https://get.docker.com | sh && usermod -aG docker " + shQuote(device.user),
                    rebootAfter = true,
                    helpSlug = "20-docker"
                )
            } else {
                missing = null
                val listCmd = "ps -a --format '{{json .}}'"
                var r = client.exec(docker(listCmd), 20_000)
                if (!r.ok && !useSudo && (r.err.contains("permission denied", true) || r.err.contains("Got permission", true))) {
                    useSudo = true
                    r = client.exec(client.sudo("docker $listCmd"), 20_000)
                }
                containers = r.out.lines().filter { it.trim().startsWith("{") }.mapNotNull { l ->
                    runCatching {
                        val o = JSONObject(l)
                        Container(
                            id = o.optString("ID"),
                            name = o.optString("Names"),
                            image = o.optString("Image"),
                            state = o.optString("State"),
                            status = o.optString("Status"),
                            ports = o.optString("Ports")
                        )
                    }.getOrNull()
                }.sortedWith(compareBy({ it.state != "running" }, { it.name.lowercase() }))
                error = if (!r.ok) r.text else null
            }
        } catch (e: Exception) {
            error = friendlyError(e)
        }
        loading = false
    }

    fun run(title: String, args: String, reload: Boolean) {
        output = title to null
        running = true
        scope.launch {
            val text = try {
                val r = client.exec(docker(args), 120_000)
                if (r.ok) r.text.ifBlank { tr("Erledigt.") } else tr("Fehler (Exit ${r.code}):\n${r.text}")
            } catch (e: Exception) {
                friendlyError(e)
            }
            output = title to text
            running = false
            if (reload) refresh++
        }
    }

    PiScaffold(
        title = "Docker",
        subtitle = tr("${containers.count { it.state == "running" }} von ${containers.size} laufen · ${device.displayName}"),
        onBack = onBack,
        actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) } }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { ErrorCard(it, Modifier.padding(12.dp)) }
            missing?.let { MissingToolCard(device, it, Modifier.padding(12.dp), onHelp = onHelp, onInstalled = { refresh++ }) }
            if (!loading && error == null && missing == null && containers.isEmpty()) {
                Text(tr("Keine Container vorhanden."), color = Muted, modifier = Modifier.padding(16.dp))
            }
            LazyColumn(
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(containers, key = { it.id }) { c ->
                    Card(
                        Modifier.fillMaxWidth().clickable { selected = c },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            val color = when (c.state) {
                                "running" -> PiGreen
                                "paused", "restarting" -> Amber
                                "exited", "dead" -> Danger
                                else -> Muted
                            }
                            Box(Modifier.size(12.dp).background(color, CircleShape))
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(c.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(c.image, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(c.status, color = color, style = MaterialTheme.typography.labelSmall)
                                if (c.ports.isNotBlank()) {
                                    Text(c.ports, color = Muted, style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selected?.let { c ->
        val id = shQuote(c.id)
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(c.name) },
            text = {
                Column {
                    Text(c.image, color = Muted)
                    Text(c.status, modifier = Modifier.padding(top = 4.dp))
                    Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState())) {
                        if (c.state == "running") {
                            TextButton(onClick = { selected = null; run(tr("${c.name}: Neustart"), "restart $id", true) }) { Text(tr("Neustart")) }
                            TextButton(onClick = { selected = null; run(tr("${c.name}: Stopp"), "stop $id", true) }) { Text(tr("Stopp"), color = Danger) }
                        } else {
                            TextButton(onClick = { selected = null; run(tr("${c.name}: Start"), "start $id", true) }) { Text("Start") }
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton(onClick = { selected = null; run(tr("${c.name}: Logs"), "logs --tail 200 $id 2>&1", false) }) { Text("Logs") }
                        TextButton(onClick = { selected = null; run(tr("${c.name}: Statistik"), "stats --no-stream $id", false) }) { Text(tr("Auslastung")) }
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
