package de.firemay.picommand.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.data.WebLink
import de.firemay.picommand.i18n.I18n
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.b64Pipe
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.MissingTool
import de.firemay.picommand.ui.MissingToolCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.OutputDialog
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch
import org.json.JSONArray

private data class AppParam(val key: String, val label: String, val type: String, val default: String)
private data class StoreApp(
    val id: String, val name: String, val category: String, val desc: String, val port: Int, val path: String, val https: Boolean,
    val ports: List<Int>, val params: List<AppParam>, val compose: String, val prepare: String, val post: String
)

private fun loadApps(context: Context): List<StoreApp> {
    val arr = JSONArray(context.assets.open("apps.json").bufferedReader().use { it.readText() })
    val en = I18n.current == "en"
    return (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        val ps = o.optJSONArray("params") ?: JSONArray()
        StoreApp(
            o.getString("id"), o.getString("name"), o.optString("category"), o.optString(if (en) "en" else "de"),
            o.optInt("port"), o.optString("path", "/"), o.optBoolean("https"),
            (o.optJSONArray("ports") ?: JSONArray()).let { a -> (0 until a.length()).map { a.getInt(it) } },
            (0 until ps.length()).map { j ->
                val p = ps.getJSONObject(j)
                AppParam(p.getString("key"), p.optString(if (en) "en" else "de"), p.optString("type", "text"), p.optString("default"))
            },
            o.getString("compose"), o.optString("prepare"), o.optString("post")
        )
    }
}

private const val APPS_DIR = "/opt/picommand-apps"

/** Pi-App-Store: beliebte Programme als Docker-Container mit einem Tipp installieren. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppStoreScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val apps = remember { loadApps(context) }
    var category by remember { mutableStateOf("all") }
    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    var hasDocker by remember { mutableStateOf<Boolean?>(null) }
    var installed by remember { mutableStateOf(setOf<String>()) }
    var runningApps by remember { mutableStateOf(setOf<String>()) }
    var env by remember { mutableStateOf(mapOf<String, String>()) }
    var serials by remember { mutableStateOf(listOf<String>()) }
    var install by remember { mutableStateOf<StoreApp?>(null) }
    var remove by remember { mutableStateOf<StoreApp?>(null) }
    var output by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var running by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        loading = true
        try {
            val r = client.exec(
                "export LC_ALL=C; command -v docker >/dev/null && echo '@@DOCKER@@'; " +
                    "ls $APPS_DIR 2>/dev/null | sed 's/^/APP=/'; " +
                    "docker ps --format '{{.Names}}' 2>/dev/null | sed 's/^/RUN=/' || sudo -n docker ps --format '{{.Names}}' 2>/dev/null | sed 's/^/RUN=/'; " +
                    "echo \"TZ=\$(cat /etc/timezone 2>/dev/null || timedatectl show -p Timezone --value 2>/dev/null || echo Europe/Berlin)\"; " +
                    "echo \"PUID=\$(id -u ${shQuote(device.user)})\"; echo \"PGID=\$(id -g ${shQuote(device.user)})\"; " +
                    "ls /dev/serial/by-id/* 2>/dev/null | sed 's/^/SER=/'", 20_000
            )
            val lines = r.out.lines()
            hasDocker = r.out.contains("@@DOCKER@@")
            installed = lines.filter { it.startsWith("APP=") }.map { it.removePrefix("APP=") }.toSet()
            runningApps = lines.filter { it.startsWith("RUN=") }.map { it.removePrefix("RUN=") }.toSet()
            env = lines.filter { it.startsWith("TZ=") || it.startsWith("PUID=") || it.startsWith("PGID=") }
                .associate { it.substringBefore('=') to it.substringAfter('=').trim() } + ("USER" to device.user)
            serials = lines.filter { it.startsWith("SER=") }.map { it.removePrefix("SER=") }
        } catch (e: Exception) {
            output = tr("Fehler") to friendlyError(e)
        }
        loading = false
    }

    fun fill(text: String, values: Map<String, String>): String {
        var t = text
        (env + values).forEach { (k, v) -> t = t.replace("{{$k}}", v) }
        return t
    }

    fun doInstall(app: StoreApp, values: Map<String, String>) {
        output = tr("${app.name} installieren") to null
        running = true
        scope.launch {
            val text = try {
                val dir = "$APPS_DIR/${app.id}"
                val portCheck = app.ports.joinToString(" ") { it.toString() }
                val cmd = buildString {
                    append("export LC_ALL=C; ")
                    // Ports frei?
                    append("busy=''; for p in $portCheck; do ss -Hlntu 2>/dev/null | awk '{print \$5}' | grep -qE \"[:.]\$p\$\" && busy=\"\$busy \$p\"; done; ")
                    append("if [ -n \"\$busy\" ]; then echo \"@@PORTS@@\$busy\"; exit 0; fi; ")
                    append("mkdir -p ${shQuote(dir)} && cd ${shQuote(dir)} && ")
                    append(b64Pipe(fill(app.compose, values)) + " > docker-compose.yml && ")
                    // enthält teils Passwörter: nur root und die Gruppe docker
                    append("{ chgrp docker docker-compose.yml 2>/dev/null; chmod 640 docker-compose.yml; } && ")
                    if (app.prepare.isNotBlank()) append("(" + fill(app.prepare, values) + ") && ")
                    append("(docker compose up -d 2>&1 || docker-compose up -d 2>&1) && ")
                    if (app.post.isNotBlank()) append("sleep 3 && (" + fill(app.post, values) + ") ; ")
                    append("echo '@@OK@@'")
                }
                val r = client.exec(client.sudo(cmd), 30 * 60_000)
                when {
                    r.out.contains("@@PORTS@@") -> tr("Diese Ports sind auf dem Pi schon belegt: ") + r.out.substringAfter("@@PORTS@@").lines().first().trim() +
                        tr("\nVermutlich läuft schon ein anderes Programm darauf (z. B. Pi-hole und AdGuard gleichzeitig). Bitte erst das andere Programm stoppen.")
                    r.out.contains("@@OK@@") -> {
                        if (app.port > 0) DeviceStore.update(device.id) { d ->
                            if (d.webLinks.any { it.port == app.port }) d
                            else d.copy(webLinks = d.webLinks + WebLink(name = app.name, port = app.port, target = "localhost", path = app.path.ifBlank { "/" }, https = app.https))
                        }
                        tr("${app.name} läuft.") + (if (app.port > 0) tr("\nAufruf: ") + (if (app.https) "https" else "http") + "://${device.host}:${app.port}${app.path}" +
                            tr("\nDer Link liegt jetzt auch unter „Web-UIs“ – funktioniert dort auch unterwegs.") else "") +
                            "\n\n" + r.text.takeLast(1500)
                    }
                    else -> tr("Installation fehlgeschlagen:\n") + r.text.takeLast(3000)
                }
            } catch (e: Exception) { tr("Fehler: ") + friendlyError(e) }
            output = output?.first.orEmpty() to text
            running = false
            refresh++
        }
    }

    fun doRemove(app: StoreApp, deleteData: Boolean) {
        output = tr("${app.name} entfernen") to null
        running = true
        scope.launch {
            val dir = "$APPS_DIR/${app.id}"
            val text = try {
                val r = client.exec(client.sudo(
                    "cd ${shQuote(dir)} && (docker compose down 2>&1 || docker-compose down 2>&1); " +
                        (if (deleteData) "cd / && rm -rf ${shQuote(dir)} && echo '" + tr("Programm und Daten entfernt.") + "'"
                        else "mv ${shQuote(dir)} ${shQuote("$dir.removed-")}\$(date +%Y%m%d%H%M) && echo '" + tr("Programm gestoppt und entfernt, Daten bleiben unter /opt/picommand-apps erhalten.") + "'")), 10 * 60_000)
                DeviceStore.update(device.id) { d -> d.copy(webLinks = d.webLinks.filterNot { it.port == app.port && it.name == app.name }) }
                r.text
            } catch (e: Exception) { tr("Fehler: ") + friendlyError(e) }
            output = output?.first.orEmpty() to text
            running = false
            refresh++
        }
    }

    val cats = listOf("all" to tr("Alle"), "net" to tr("Netzwerk"), "home" to tr("Smart Home"), "media" to tr("Medien"), "files" to tr("Dateien"), "tools" to tr("Werkzeuge"))
    PiScaffold(
        title = tr("App-Store"),
        subtitle = tr("${installed.size} installiert") + " · " + device.displayName,
        onBack = onBack,
        actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) } }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (hasDocker == false) {
                MissingToolCard(
                    device,
                    MissingTool(
                        title = tr("Docker wird benötigt"),
                        text = tr("Alle Programme im App-Store laufen als Docker-Container – sauber getrennt und mit einem Tipp wieder entfernbar. Dafür muss einmalig Docker installiert werden."),
                        installLabel = tr("Docker installieren"),
                        installCmd = "command -v curl >/dev/null || (apt-get update -qq && apt-get install -y curl); " +
                            "curl -fsSL https://get.docker.com | sh && usermod -aG docker " + shQuote(device.user),
                        rebootAfter = true
                    ),
                    Modifier.padding(12.dp),
                    onInstalled = { refresh++ }
                )
            }
            LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        cats.forEach { (k, l) -> FilterChip(selected = category == k, onClick = { category = k }, label = { Text(l) }) }
                    }
                }
                items(apps.filter { category == "all" || it.category == category }, key = { it.id }) { app ->
                    val isInst = app.id in installed
                    val isRun = app.id in runningApps
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(app.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                if (isInst) Text(if (isRun) tr("läuft") else tr("gestoppt"), color = if (isRun) PiGreen else Amber,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            Text(app.desc, style = MaterialTheme.typography.bodySmall, color = Muted)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!isInst) Button(enabled = hasDocker == true && !running, onClick = { install = app }) { Text(tr("Installieren")) }
                                else {
                                    if (app.port > 0) OutlinedButton(onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW,
                                                Uri.parse((if (app.https) "https" else "http") + "://${de.firemay.picommand.ssh.activeHosts[device.id] ?: device.host}:${app.port}${app.path}")))
                                        }
                                    }) { Text(tr("Öffnen")) }
                                    TextButton(enabled = !running, onClick = { remove = app }) { Text(tr("Entfernen"), color = Danger) }
                                }
                            }
                        }
                    }
                }
                item {
                    Text(tr("Installiert wird nach /opt/picommand-apps/<name>. Die Programme starten nach einem Neustart automatisch. Aktualisieren geht über die Docker-Kachel („Auf neue Versionen prüfen“)."),
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }
    }

    install?.let { app ->
        val values = remember(app.id) { mutableStateMapOf<String, String>().apply { app.params.forEach { put(it.key, fill(it.default, emptyMap())) } } }
        val bad = Regex("[\"'\\\\$` ]")
        val valid = app.params.all { p -> values[p.key].orEmpty().isNotBlank() && !bad.containsMatchIn(values[p.key].orEmpty()) }
        AlertDialog(
            onDismissRequest = { install = null },
            title = { Text(tr("${app.name} installieren")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(app.desc, style = MaterialTheme.typography.bodySmall)
                    app.params.forEach { p ->
                        when (p.type) {
                            "serial" -> {
                                Text(p.label, style = MaterialTheme.typography.labelMedium)
                                if (serials.isEmpty()) Text(tr("Kein USB-Stick gefunden. Stick einstecken und App-Store aktualisieren."), color = Amber)
                                serials.forEach { s ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(values[p.key] == s, { values[p.key] = s })
                                        Text(s.substringAfterLast('/'), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            else -> OutlinedTextField(
                                values[p.key].orEmpty(), { values[p.key] = it }, Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text(p.label) },
                                visualTransformation = if (p.type == "password") PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                                isError = bad.containsMatchIn(values[p.key].orEmpty()),
                                supportingText = { if (bad.containsMatchIn(values[p.key].orEmpty())) Text(tr("Bitte ohne Leerzeichen, Anführungszeichen, \$ oder \\.")) }
                            )
                        }
                    }
                    if (app.ports.isNotEmpty()) Text(tr("Benutzt die Ports: ") + app.ports.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = Muted)
                    Text(tr("Das Herunterladen kann je nach Internet einige Minuten dauern."), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = { val v = values.toMap(); install = null; doInstall(app, v) }) { Text(tr("Installieren")) }
            },
            dismissButton = { TextButton(onClick = { install = null }) { Text(tr("Abbrechen")) } }
        )
    }
    remove?.let { app ->
        var deleteData by remember(app.id) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text(tr("${app.name} entfernen?")) },
            text = {
                Column {
                    Text(tr("Der Container wird gestoppt und entfernt."))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(deleteData, { deleteData = it })
                        Text(tr("Auch alle Daten und Einstellungen löschen"), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { val d = deleteData; remove = null; doRemove(app, d) }) { Text(tr("Entfernen"), color = Danger) } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text(tr("Abbrechen")) } }
        )
    }
    output?.let { (t, text) -> OutputDialog(t, text, running, onDismiss = { if (!running) output = null }) }
}
