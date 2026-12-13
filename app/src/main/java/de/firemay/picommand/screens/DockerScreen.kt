package de.firemay.picommand.screens

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.SystemUpdate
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
    var updCheck by remember { mutableStateOf(false) }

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
        actions = {
            if (missing == null && containers.isNotEmpty())
                IconButton(onClick = { updCheck = true }) { Icon(Icons.Filled.SystemUpdate, tr("Auf neue Versionen prüfen")) }
            IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) }
        }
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
    if (updCheck) {
        DockerUpdateDialog(client, { args -> docker(args) }, onClose = { changed -> updCheck = false; if (changed) refresh++ })
    }
    output?.let { (title, text) ->
        OutputDialog(title, text, running, onDismiss = { if (!running) output = null })
    }
}


private data class DockerUpdate(val name: String, val image: String, val dir: String, val service: String, val files: String)

/** Zieht für alle Container das Image neu und zeigt, welche eine neuere Version haben. Compose-Container lassen sich direkt neu erstellen. */
@Composable
private fun DockerUpdateDialog(client: de.firemay.picommand.ssh.SshClient, docker: (String) -> String, onClose: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf("ask") } // ask, checking, result
    var updates by remember { mutableStateOf<List<DockerUpdate>>(emptyList()) }
    var log by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var changed by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(setOf<String>()) }

    fun check() {
        phase = "checking"
        scope.launch {
            try {
                // Für jedes Image einmal ziehen, dann Image-ID des Containers mit der neuesten vergleichen
                val viaSudo = docker("").contains("sudo")
                val script = "D=docker; " +
                    "for c in \$(\$D ps -a --format '{{.Names}}'); do " +
                    "img=\$(\$D inspect -f '{{.Config.Image}}' \"\$c\"); cur=\$(\$D inspect -f '{{.Image}}' \"\$c\"); " +
                    "case \"\$img\" in sha256:*) continue;; esac; " +
                    "\$D pull -q \"\$img\" >/dev/null 2>&1; new=\$(\$D image inspect -f '{{.Id}}' \"\$img\" 2>/dev/null); " +
                    "dir=\$(\$D inspect -f '{{index .Config.Labels \"com.docker.compose.project.working_dir\"}}' \"\$c\"); " +
                    "svc=\$(\$D inspect -f '{{index .Config.Labels \"com.docker.compose.service\"}}' \"\$c\"); " +
                    "fil=\$(\$D inspect -f '{{index .Config.Labels \"com.docker.compose.project.config_files\"}}' \"\$c\"); " +
                    "[ -n \"\$new\" ] && [ \"\$cur\" != \"\$new\" ] && echo \"UPD|\$c|\$img|\$dir|\$svc|\$fil\"; done; echo '@@DONE@@'"
                val r = client.exec(if (viaSudo) client.sudo(script) else script, 30 * 60_000)
                updates = r.out.lines().filter { it.startsWith("UPD|") }.map {
                    val p = it.split('|')
                    DockerUpdate(p.getOrElse(1) { "" }, p.getOrElse(2) { "" }, p.getOrElse(3) { "" }, p.getOrElse(4) { "" }, p.getOrElse(5) { "" })
                }
                if (!r.out.contains("@@DONE@@")) log = r.text.takeLast(2000)
            } catch (e: Exception) {
                log = de.firemay.picommand.ssh.friendlyError(e)
            }
            phase = "result"
        }
    }

    fun recreate(u: DockerUpdate) {
        busy = u.name
        scope.launch {
            try {
                val files = u.files.split(',').filter { it.isNotBlank() }.joinToString(" ") { "-f " + shQuote(it) }
                val cmd = "cd ${shQuote(u.dir)} && (docker compose $files up -d ${shQuote(u.service)} 2>&1 || docker-compose $files up -d ${shQuote(u.service)} 2>&1)"
                val r = client.exec(if (docker("").contains("sudo")) client.sudo(cmd) else cmd, 15 * 60_000)
                log = r.text.takeLast(2000)
                if (r.ok) { done = done + u.name; changed = true }
            } catch (e: Exception) {
                log = de.firemay.picommand.ssh.friendlyError(e)
            }
            busy = null
        }
    }

    AlertDialog(
        onDismissRequest = { if (phase != "checking" && busy == null) onClose(changed) },
        title = { Text(tr("Container-Updates")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (phase) {
                    "ask" -> Text(tr("PiCommand lädt für jeden Container die neueste Version des Images herunter und vergleicht sie mit der laufenden. Laufende Container werden dabei nicht verändert.\n\nDas kann je nach Anzahl und Internet einige Minuten dauern."))
                    "checking" -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(tr("Prüfe und lade neue Versionen … bitte warten."))
                    }
                    else -> {
                        if (updates.isEmpty()) Text(tr("Alle Container sind auf dem neuesten Stand."), color = PiGreen)
                        else {
                            Text(tr("Für diese Container gibt es eine neuere Version. Die neue Version ist schon heruntergeladen, der Container läuft aber noch mit der alten."),
                                style = MaterialTheme.typography.bodySmall, color = Muted)
                            updates.forEach { u ->
                                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                        Text(u.name, fontWeight = FontWeight.SemiBold)
                                        Text(u.image, style = MaterialTheme.typography.bodySmall, color = Muted)
                                        when {
                                            u.name in done -> Text(tr("✓ Mit neuer Version neu gestartet"), color = PiGreen)
                                            u.dir.isNotBlank() && u.service.isNotBlank() -> TextButton(enabled = busy == null, onClick = { recreate(u) }) {
                                                Text(if (busy == u.name) tr("Aktualisiere …") else tr("Jetzt aktualisieren"))
                                            }
                                            else -> Text(tr("Nicht mit Docker Compose erstellt – der Container muss mit seinen ursprünglichen Einstellungen neu angelegt werden (z. B. über Portainer oder den ursprünglichen docker-run-Befehl)."),
                                                style = MaterialTheme.typography.bodySmall, color = Amber)
                                        }
                                    }
                                }
                            }
                        }
                        if (log.isNotBlank()) Text(log, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Muted)
                    }
                }
            }
        },
        confirmButton = {
            when (phase) {
                "ask" -> TextButton(onClick = { check() }) { Text(tr("Prüfen")) }
                "result" -> TextButton(enabled = busy == null, onClick = { onClose(changed) }) { Text(tr("Schließen")) }
                else -> {}
            }
        },
        dismissButton = { if (phase == "ask") TextButton(onClick = { onClose(false) }) { Text(tr("Abbrechen")) } }
    )
}
