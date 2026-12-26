package de.firemay.picommand.screens

import androidx.compose.runtime.LaunchedEffect
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.data.DeviceStore
import androidx.compose.runtime.toMutableStateList
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.TextButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Tune
import de.firemay.picommand.i18n.tr

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.painterResource
import de.firemay.picommand.R
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.PiScripts
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.terminal.TerminalSessions
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import de.firemay.picommand.ui.Raspberry
import kotlinx.coroutines.launch

/** Funktionen, die unter LibreELEC nicht laufen (kein apt, kein Python, schreibgeschütztes System) */
private val LIBREELEC_UNSUPPORTED = setOf("docker", "homeassistant", "notify", "sensors", "camera", "gpio", "drives", "appstore", "tailscale", "samba", "firewall", "ai", "desktop")

private data class Feature(val key: String, val title: String, val icon: Int)

private val features = listOf(
    Feature("dashboard", "Monitor", R.drawable.menu_dashboard),
    Feature("doctor", tr("Pi-Doktor"), R.drawable.menu_doctor),
    Feature("appstore", tr("App-Store"), R.drawable.menu_appstore),
    Feature("terminal", "Terminal", R.drawable.menu_terminal),
    Feature("desktop", "Desktop", R.drawable.menu_desktop),
    Feature("files", tr("Dateien"), R.drawable.menu_files),
    Feature("commands", tr("Befehle"), R.drawable.menu_commands),
    Feature("processes", tr("Prozesse"), R.drawable.menu_processes),
    Feature("services", tr("Dienste"), R.drawable.menu_services),
    Feature("docker", "Docker", R.drawable.menu_docker),
    Feature("logs", "Logs", R.drawable.menu_logs),
    Feature("network", tr("Netzwerk"), R.drawable.menu_network),
    Feature("tailscale", "Tailscale", R.drawable.menu_tailscale),
    Feature("drives", tr("Laufwerke"), R.drawable.menu_drives),
    Feature("samba", tr("Freigaben (NAS)"), R.drawable.menu_samba),
    Feature("firewall", tr("Firewall"), R.drawable.menu_firewall),
    Feature("ai", tr("KI-Zugang"), R.drawable.menu_ai),
    Feature("backup", tr("Backup"), R.drawable.menu_backup),
    Feature("web", tr("Web-UIs"), R.drawable.menu_web),
    Feature("cron", tr("Zeitpläne"), R.drawable.menu_cron),
    Feature("bootconfig", "config.txt", R.drawable.menu_config),
    Feature("homeassistant", "Home Assistant", R.drawable.menu_homeassistant),
    Feature("notify", tr("Meldungen"), R.drawable.menu_notify),
    Feature("gpio", "GPIO", R.drawable.menu_gpio),
    Feature("camera", tr("Kamera"), R.drawable.menu_camera),
    Feature("sensors", tr("Sensoren"), R.drawable.menu_sensors),
    Feature("kodi", "Kodi", R.drawable.menu_kodi),
    Feature("info", "Info", R.drawable.menu_info),
    Feature("pinout", "Pinout", R.drawable.menu_pinout),
)

@Composable
fun DeviceHomeScreen(device: Device, onBack: () -> Unit, onOpen: (String) -> Unit, onEdit: () -> Unit, onHelp: () -> Unit) {
    var confirm by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val client = SshManager.get(device)
    val demo = de.firemay.picommand.demo.DemoPi.isDemo(device)
    val activeTerminals by TerminalSessions.active.collectAsState()
    var customize by remember { mutableStateOf(false) }
    // Aktueller Stand aus dem Speicher (Kacheln können hier geändert werden)
    val devices by DeviceStore.devices.collectAsState()
    val cur = devices.firstOrNull { it.id == device.id } ?: device
    val ordered = remember(cur.tileOrder) {
        val byKey = features.associateBy { it.key }
        (cur.tileOrder.mapNotNull { byKey[it] } + features.filter { it.key !in cur.tileOrder })
    }
    // Kacheln, die je nach System keinen Sinn ergeben
    val unsupported = buildSet {
        if (!cur.hasKodi) add("kodi")
        if (cur.isLibreElec) addAll(LIBREELEC_UNSUPPORTED)
    }
    val visible = ordered.filter { it.key !in cur.hiddenTiles && it.key !in unsupported }

    // System erkennen (LibreELEC, Kodi vorhanden?) – einmal pro Aufruf, still im Hintergrund
    LaunchedEffect(device.id) {
        runCatching {
            val r = client.exec(
                ". /etc/os-release 2>/dev/null; echo \"OS=\$ID\"; " +
                    "for d in /storage/.kodi \"\$HOME/.kodi\"; do [ -d \"\$d/userdata\" ] && { echo \"KODI=\$d\"; break; }; done", 10_000
            )
            val os = r.out.lines().firstOrNull { it.startsWith("OS=") }?.removePrefix("OS=")?.trim().orEmpty()
            val kodi = r.out.lines().firstOrNull { it.startsWith("KODI=") }?.removePrefix("KODI=")?.trim().orEmpty()
            if (r.ok && (os != cur.os || kodi != cur.kodiDir)) {
                DeviceStore.update(device.id) { it.copy(os = os, kodiDir = kodi) }
            }
        }
    }

    // Liegen auf dem Pi noch Skripte einer älteren App-Version?
    var outdated by remember(device.id) { mutableStateOf<List<PiScripts.Outdated>>(emptyList()) }
    var scriptsBusy by remember { mutableStateOf(false) }
    var scriptsError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(device.id) { if (!demo) runCatching { outdated = PiScripts.check(client) } }
    fun updateScripts() {
        scriptsBusy = true
        scriptsError = null
        scope.launch {
            try {
                scriptsError = PiScripts.update(client, outdated)
                outdated = PiScripts.check(client)
                if (outdated.isEmpty()) Toast.makeText(context, tr("Der Pi ist auf dem neuesten Stand."), Toast.LENGTH_LONG).show()
                else if (scriptsError == null) scriptsError = tr("Konnte nicht alles aktualisieren.")
            } catch (e: Exception) { scriptsError = de.firemay.picommand.ssh.friendlyError(e) }
            scriptsBusy = false
        }
    }

    fun power(reboot: Boolean) {
        if (demo) { Toast.makeText(context, tr("Das geht in der Demo nicht, sondern nur mit einem echten Pi."), Toast.LENGTH_LONG).show(); return }
        scope.launch {
            val cmd = if (reboot) "sleep 1; reboot" else "sleep 1; poweroff"
            val msg = try {
                val r = client.exec(client.sudo("nohup sh -c '$cmd' >/dev/null 2>&1 &"), 15_000)
                if (r.ok) (if (reboot) tr("Pi startet neu …") else tr("Pi fährt herunter …")) else tr("Fehler: ${r.text}")
            } catch (e: Exception) {
                if (reboot) tr("Neustart ausgelöst") else tr("Herunterfahren ausgelöst")
            }
            SshManager.disconnect(device.id)
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    PiScaffold(
        title = device.displayName,
        subtitle = "${device.user}@${de.firemay.picommand.ssh.activeHosts[device.id] ?: device.host}",
        onBack = onBack,
        actions = {
            IconButton(onClick = { customize = true }) { Icon(Icons.Filled.Tune, tr("Kacheln anpassen")) }
            IconButton(onClick = onHelp) { Icon(Icons.AutoMirrored.Filled.HelpOutline, tr("Hilfe & Anleitungen")) }
            if (!demo) IconButton(onClick = onEdit) { Icon(Icons.Filled.Settings, tr("Einstellungen")) }
        }
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 112.dp), // Handy: 3 Spalten, Tablet: entsprechend mehr
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (cur.isLibreElec && cur.password == "libreelec") {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF2A2310))) {
                        Column(Modifier.padding(14.dp)) {
                            Text(tr("Standardpasswort aktiv"), fontWeight = FontWeight.SemiBold, color = Amber)
                            Text(tr("Dieser LibreELEC-Pi nutzt noch das Standardpasswort „libreelec“. Jeder im Netz kann sich damit anmelden. Ändere es im Terminal mit dem Befehl passwd und trage das neue Passwort danach in PiCommand ein."),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (outdated.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                de.firemay.picommand.ui.PiScriptsCard(outdated, scriptsBusy, scriptsError) { updateScripts() }
            }
            if (demo) item(span = { GridItemSpan(maxLineSpan) }) {
                de.firemay.picommand.ui.DemoNote(tr("Dieser Pi ist erfunden, du kannst hier nichts kaputt machen. Tippe dich einfach durch.")) {
                    de.firemay.picommand.terminal.TerminalSessions.close(device.id)
                    SshManager.disconnect(device.id)
                    onBack()
                    DeviceStore.delete(device.id)
                }
            }
            if (!cur.isLibreElec && !demo) item(span = { GridItemSpan(maxLineSpan) }) { UpdatesBanner(device) }
            items(visible, key = { it.key }) { f ->
                Card(
                    modifier = Modifier.aspectRatio(1f).clip(RoundedCornerShape(20.dp)).clickable { onOpen(f.key) },
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Image(painterResource(f.icon), contentDescription = null, modifier = Modifier.size(64.dp))
                        if (f.key == "terminal" && activeTerminals.any { it.device.id == device.id }) {
                            Text(tr("● läuft"), color = PiGreen, style = MaterialTheme.typography.labelSmall)
                        }
                        Text(
                            f.title,
                            modifier = Modifier.padding(top = 2.dp),
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(onClick = { confirm = "reboot" }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.RestartAlt, null, tint = Amber)
                        Text(tr("Neustart"), modifier = Modifier.padding(start = 6.dp))
                    }
                    OutlinedButton(onClick = { confirm = "shutdown" }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.PowerSettingsNew, null, tint = Danger)
                        Text(tr("Herunterfahren"), modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            if (!demo) item(span = { GridItemSpan(maxLineSpan) }) {
                OutlinedButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Edit, null)
                    Text(tr("Verbindung bearbeiten"), modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }

    if (customize) {
        TileDialog(
            ordered = ordered.filter { it.key !in unsupported },
            hidden = cur.hiddenTiles,
            onSave = { order, hidden ->
                DeviceStore.update(device.id) { it.copy(tileOrder = order, hiddenTiles = hidden) }
                customize = false
            },
            onDismiss = { customize = false }
        )
    }

    when (confirm) {
        "reboot" -> ConfirmDialog(tr("Neu starten?"), tr("${device.displayName} jetzt neu starten?"), tr("Neustart"),
            onConfirm = { power(true) }, onDismiss = { confirm = null })
        "shutdown" -> ConfirmDialog(tr("Herunterfahren?"), tr("${device.displayName} jetzt herunterfahren? Zum Einschalten brauchst du Strom-Reset oder Wake-on-LAN."),
            tr("Herunterfahren"), danger = true, onConfirm = { power(false) }, onDismiss = { confirm = null })
    }
}


/** Kacheln ein-/ausblenden und sortieren */
@Composable
private fun TileDialog(ordered: List<Feature>, hidden: List<String>, onSave: (List<String>, List<String>) -> Unit, onDismiss: () -> Unit) {
    val list = remember { ordered.toMutableStateList() }
    val off = remember { hidden.toMutableStateList() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Kacheln anpassen")) },
        text = {
            Column {
                Text(tr("Haken entfernen = Kachel ausblenden. Mit den Pfeilen änderst du die Reihenfolge."),
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                LazyColumn(Modifier.heightIn(max = 420.dp).padding(top = 8.dp)) {
                    itemsIndexed(list, key = { _, f -> f.key }) { i, f ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(f.key !in off, { on -> if (on) off.remove(f.key) else off.add(f.key) })
                            Image(painterResource(f.icon), null, Modifier.size(28.dp))
                            Text(f.title, Modifier.weight(1f).padding(start = 8.dp),
                                color = if (f.key in off) Muted else MaterialTheme.colorScheme.onSurface)
                            IconButton(enabled = i > 0, onClick = { list.add(i - 1, list.removeAt(i)) }) {
                                Icon(Icons.Filled.KeyboardArrowUp, tr("Nach oben"))
                            }
                            IconButton(enabled = i < list.size - 1, onClick = { list.add(i + 1, list.removeAt(i)) }) {
                                Icon(Icons.Filled.KeyboardArrowDown, tr("Nach unten"))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(list.map { it.key }, off.toList()) }) { Text(tr("Speichern")) } },
        dismissButton = {
            Row {
                TextButton(onClick = { onSave(emptyList(), emptyList()) }) { Text(tr("Standard")) }
                TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) }
            }
        }
    )
}
