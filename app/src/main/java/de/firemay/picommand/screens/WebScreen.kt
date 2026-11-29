package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.data.WebLink
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.Tunnels
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch

/** Ports, die sicher keine Weboberfläche sind */
private val NOT_WEB = setOf(22, 25, 53, 111, 139, 445, 631, 1883, 1884, 5353, 3306, 5432, 6379, 27017)

/** Bekannte Web-Oberflächen, die beim Suchen erkannt werden */
private val KNOWN_PORTS = mapOf(
    80 to "Webserver", 443 to tr("Webserver (HTTPS)"), 8123 to "Home Assistant", 9000 to "Portainer",
    9443 to tr("Portainer (HTTPS)"), 1880 to "Node-RED", 3000 to "Grafana", 8080 to tr("Web-Oberfläche"),
    8081 to tr("Web-Oberfläche"), 8096 to "Jellyfin", 32400 to "Plex", 19999 to "Netdata", 9090 to tr("Cockpit / Prometheus"),
    8086 to "InfluxDB", 5000 to tr("Web-App"), 8000 to tr("Web-App"), 8443 to tr("Web-Oberfläche (HTTPS)"), 81 to "Nginx Proxy Manager",
    8384 to "Syncthing", 8090 to tr("Web-Oberfläche"), 3001 to "Uptime Kuma", 8888 to tr("Web-Oberfläche"), 9091 to "Transmission",
    10000 to "Webmin", 4533 to "Navidrome", 8989 to "Sonarr", 7878 to "Radarr", 5001 to tr("Web-App (HTTPS)")
)

@Composable
fun WebScreen(device: Device, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tunnels by Tunnels.active.collectAsState()
    var edit by remember { mutableStateOf<WebLink?>(null) }
    var opening by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<List<WebLink>?>(null) }
    var searching by remember { mutableStateOf(false) }

    fun save(link: WebLink) {
        DeviceStore.update(device.id) { d ->
            val list = d.webLinks.toMutableList()
            val i = list.indexOfFirst { it.id == link.id }
            if (i >= 0) list[i] = link else list.add(link)
            d.copy(webLinks = list)
        }
    }

    fun open(link: WebLink) {
        opening = link.id
        scope.launch {
            try {
                val t = Tunnels.open(device, link)
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(t.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                Toast.makeText(context, tr("Tunnel fehlgeschlagen: ") + friendlyError(e), Toast.LENGTH_LONG).show()
            } finally {
                opening = null
            }
        }
    }

    fun search() {
        searching = true
        scope.launch {
            found = try {
                val client = SshManager.get(device)
                val r = client.exec("ss -tlnH 2>/dev/null", 15_000)
                val known = device.webLinks.map { it.port }.toSet()
                val ports = r.out.lines().mapNotNull { l ->
                    val local = l.trim().split(Regex("\\s+")).getOrNull(3) ?: return@mapNotNull null
                    local.substringAfterLast(':').toIntOrNull()
                }.distinct().sorted()
                    .filter { it !in known && it !in NOT_WEB }
                // Nur Ports anzeigen, die wirklich per HTTP(S) antworten (curl ist auf Raspberry Pi OS vorhanden)
                val probe = if (ports.isEmpty()) "" else client.exec(
                    "command -v curl >/dev/null || { echo NOCURL; exit 0; }; for p in ${ports.joinToString(" ")}; do " +
                            "c=$(curl -s -o /dev/null -m 2 -w '%{http_code}' http://127.0.0.1:\$p/ 2>/dev/null); " +
                            "[ \"\$c\" = 000 ] && c=$(curl -sk -o /dev/null -m 2 -w 'S%{http_code}' https://127.0.0.1:\$p/ 2>/dev/null); " +
                            "echo \"\$p \$c\"; done", 60_000
                ).out
                val web: Map<Int, Boolean>? = if (probe.contains("NOCURL")) null else probe.lines().mapNotNull { l ->
                    val f = l.trim().split(" ")
                    val port = f.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
                    val code = f.getOrNull(1) ?: ""
                    if (code.isEmpty() || code == "000" || code == "S000") null else port to code.startsWith("S")
                }.toMap()
                ports.filter { web == null || it in web }
                    .map { p ->
                        WebLink(name = KNOWN_PORTS[p] ?: "", port = p,
                            https = web?.get(p) ?: (p in setOf(443, 8443, 9443, 5001)))
                    }
            } catch (e: Exception) {
                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
                null
            }
            searching = false
        }
    }

    PiScaffold(
        title = tr("Web-Oberflächen"), subtitle = device.displayName, onBack = onBack,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { edit = WebLink(name = "", port = 80) },
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text(tr("Hinzufügen")) }
            )
        }
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(
                    tr("Öffnet Weboberflächen des Pi (z. B. Home Assistant, Portainer, Pi-hole) sicher über SSH – ") +
                            tr("auch wenn der Port im Netzwerk nicht freigegeben ist. Der Tunnel bleibt offen, ") +
                            tr("solange er in der Benachrichtigung angezeigt wird."),
                    color = Muted, style = MaterialTheme.typography.bodySmall
                )
            }
            if (device.webLinks.isEmpty()) {
                item {
                    Text(tr("Noch keine Web-Oberfläche angelegt. Tippe auf „Dienste suchen“ oder „Hinzufügen“."),
                        modifier = Modifier.padding(vertical = 12.dp))
                }
            }
            items(device.webLinks, key = { it.id }) { link ->
                val tunnel = tunnels.firstOrNull { it.device.id == device.id && it.link.id == link.id }
                val up = tunnel?.connected?.collectAsState()?.value == true
                Card(
                    Modifier.fillMaxWidth().clickable { open(link) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(link.name.ifBlank { tr("Port ${link.port}") }, style = MaterialTheme.typography.titleMedium)
                            Text(
                                (if (link.https) "https://" else "http://") +
                                        (if (link.target == "localhost") "Pi" else link.target) + ":${link.port}${link.path}",
                                color = Muted, style = MaterialTheme.typography.bodySmall
                            )
                            if (tunnel != null) {
                                Text(
                                    if (up) tr("● Tunnel offen: 127.0.0.1:${tunnel.localPort}") else tr("● Verbinde neu …"),
                                    color = if (up) PiGreen else Muted, style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        if (opening == link.id) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        } else {
                            IconButton(onClick = { open(link) }) { Icon(Icons.Filled.OpenInBrowser, tr("Öffnen")) }
                        }
                        if (tunnel != null) {
                            IconButton(onClick = { Tunnels.close(tunnel) }) { Icon(Icons.Filled.Close, tr("Tunnel schließen")) }
                        }
                        IconButton(onClick = { edit = link }) { Icon(Icons.Filled.Edit, tr("Bearbeiten")) }
                    }
                }
            }
            item {
                OutlinedButton(onClick = { search() }, enabled = !searching) {
                    Icon(Icons.Filled.Search, null)
                    Text(if (searching) tr("  Suche …") else tr("  Dienste auf dem Pi suchen"))
                }
            }
            found?.let { list ->
                item {
                    Text(
                        if (list.isEmpty()) tr("Keine weiteren Dienste gefunden.") else tr("Gefunden – antippen zum Übernehmen:"),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                items(list, key = { "f" + it.port }) { l ->
                    Card(Modifier.fillMaxWidth().clickable {
                        save(l)
                        found = found?.filterNot { it.port == l.port }
                    }) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(l.name.ifBlank { tr("Port ${l.port}") })
                                Text(
                                    (if (l.name.isBlank()) tr("Weboberfläche gefunden") else tr("Port ${l.port}")) +
                                            if (l.https) " · HTTPS" else "",
                                    color = Muted, style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Icon(Icons.Filled.Add, tr("Übernehmen"))
                        }
                    }
                }
            }
            item { Text("", Modifier.padding(bottom = 72.dp)) }
        }
    }

    edit?.let { l ->
        WebLinkDialog(
            initial = l,
            isNew = device.webLinks.none { it.id == l.id },
            onSave = { save(it); edit = null },
            onDelete = {
                Tunnels.get(device, l)?.let { Tunnels.close(it) }
                DeviceStore.update(device.id) { d -> d.copy(webLinks = d.webLinks.filterNot { it.id == l.id }) }
                edit = null
            },
            onDismiss = { edit = null }
        )
    }
}

@Composable
private fun WebLinkDialog(initial: WebLink, isNew: Boolean, onSave: (WebLink) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var port by remember { mutableStateOf(initial.port.toString()) }
    var target by remember { mutableStateOf(initial.target) }
    var path by remember { mutableStateOf(initial.path) }
    var https by remember { mutableStateOf(initial.https) }
    val p = port.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) tr("Web-Oberfläche hinzufügen") else tr("Web-Oberfläche bearbeiten")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true,
                    placeholder = { Text(tr("z. B. Pi-hole")) })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5) }, label = { Text("Port") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(100.dp))
                    OutlinedTextField(path, { path = it }, label = { Text(tr("Pfad")) }, singleLine = true,
                        placeholder = { Text("/admin") }, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(target, { target = it.trim() }, label = { Text(tr("Ziel aus Sicht des Pi")) }, singleLine = true,
                    supportingText = { Text(tr("„localhost“ = der Pi selbst. Oder ein anderes Gerät in seinem Netz, z. B. 192.168.1.1")) })
                Row(Modifier.clickable { https = !https }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(https, { https = it })
                    Text(tr("HTTPS verwenden"))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = p != null && p in 1..65535, onClick = {
                onSave(initial.copy(
                    name = name.trim(), port = p ?: 80, target = target.ifBlank { "localhost" },
                    path = path.trim().ifBlank { "/" }.let { if (it.startsWith("/")) it else "/$it" }, https = https
                ))
            }) { Text(tr("Speichern")) }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = onDelete) { Icon(Icons.Filled.Delete, null); Text(tr(" Löschen")) }
                TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) }
            }
        }
    )
}
