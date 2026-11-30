package de.firemay.picommand.screens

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
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.terminal.TerminalSessions
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import de.firemay.picommand.ui.Raspberry
import kotlinx.coroutines.launch

private data class Feature(val key: String, val title: String, val icon: Int)

private val features = listOf(
    Feature("dashboard", "Monitor", R.drawable.menu_dashboard),
    Feature("terminal", "Terminal", R.drawable.menu_terminal),
    Feature("files", tr("Dateien"), R.drawable.menu_files),
    Feature("commands", tr("Befehle"), R.drawable.menu_commands),
    Feature("processes", tr("Prozesse"), R.drawable.menu_processes),
    Feature("services", tr("Dienste"), R.drawable.menu_services),
    Feature("docker", "Docker", R.drawable.menu_docker),
    Feature("logs", "Logs", R.drawable.menu_logs),
    Feature("network", tr("Netzwerk"), R.drawable.menu_network),
    Feature("web", tr("Web-UIs"), R.drawable.menu_web),
    Feature("cron", tr("Zeitpläne"), R.drawable.menu_cron),
    Feature("bootconfig", "config.txt", R.drawable.menu_config),
    Feature("homeassistant", "Home Assistant", R.drawable.menu_homeassistant),
    Feature("notify", tr("Meldungen"), R.drawable.menu_notify),
    Feature("gpio", "GPIO", R.drawable.menu_gpio),
    Feature("camera", tr("Kamera"), R.drawable.menu_camera),
    Feature("sensors", tr("Sensoren"), R.drawable.menu_sensors),
    Feature("info", "Info", R.drawable.menu_info),
    Feature("pinout", "Pinout", R.drawable.menu_pinout),
)

@Composable
fun DeviceHomeScreen(device: Device, onBack: () -> Unit, onOpen: (String) -> Unit, onEdit: () -> Unit, onHelp: () -> Unit) {
    var confirm by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val client = SshManager.get(device)
    val activeTerminals by TerminalSessions.active.collectAsState()

    fun power(reboot: Boolean) {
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
        subtitle = "${device.user}@${device.host}",
        onBack = onBack,
        actions = {
            IconButton(onClick = onHelp) { Icon(Icons.AutoMirrored.Filled.HelpOutline, tr("Hilfe & Anleitungen")) }
            IconButton(onClick = onEdit) { Icon(Icons.Filled.Settings, tr("Einstellungen")) }
        }
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 112.dp), // Handy: 3 Spalten, Tablet: entsprechend mehr
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { UpdatesBanner(device) }
            items(features, key = { it.key }) { f ->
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
            item(span = { GridItemSpan(maxLineSpan) }) {
                OutlinedButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Edit, null)
                    Text(tr("Verbindung bearbeiten"), modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }

    when (confirm) {
        "reboot" -> ConfirmDialog(tr("Neu starten?"), tr("${device.displayName} jetzt neu starten?"), tr("Neustart"),
            onConfirm = { power(true) }, onDismiss = { confirm = null })
        "shutdown" -> ConfirmDialog(tr("Herunterfahren?"), tr("${device.displayName} jetzt herunterfahren? Zum Einschalten brauchst du Strom-Reset oder Wake-on-LAN."),
            tr("Herunterfahren"), danger = true, onConfirm = { power(false) }, onDismiss = { confirm = null })
    }
}
